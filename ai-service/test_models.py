import http.client
import json
import threading
import unittest
from datetime import date, timedelta
from http.server import ThreadingHTTPServer

from forecast import forecast
from recommend import recommend
from server import Handler


MENU = [
    {"id": 1, "category": "Mì", "price": 55000},
    {"id": 2, "category": "Trà", "price": 20000},
    {"id": 3, "category": "Mì", "price": 57000},
    {"id": 4, "category": "Kem", "price": 20000},
]


def buy(order, user, item, quantity=1):
    return dict(customerId=user, orderId=order, menuItemId=item, quantity=quantity)


def day(i, revenue):
    when = date(2026, 1, 1) + timedelta(days=i)
    return dict(date=when.isoformat(), revenue=revenue,
                items={"1": 1 + (i % 7)}, ingredients={"2": (i % 7 + 1) * 0.125})


class RecommendationTests(unittest.TestCase):
    def test_cold_start(self):
        output = recommend({"menu": MENU, "history": [buy(1, None, 2, 3), buy(2, 5, 1)]})
        self.assertEqual(output["items"][0]["menuItemId"], 2)
        self.assertIsNone(output["metrics"]["precision"])
        self.assertEqual(recommend({"menu": []})["items"], [])

    def test_context_and_personalization(self):
        result = recommend({"menu": MENU, "context": {"viewed": [1, 999]}, "limit": 2})
        self.assertEqual([row["menuItemId"] for row in result["items"]], [1, 3])
        history = [buy(1, 7, 2), buy(1, 7, 1), buy(2, 11, 1), buy(3, 2, 999)]
        result = recommend({"menu": MENU, "history": history, "customerId": 11, "limit": 2})
        self.assertEqual({row["menuItemId"] for row in result["items"]}, {1, 2})
        self.assertTrue(all(0 <= row["score"] <= 1 for row in result["items"]))

    def test_guest_baskets_are_independent(self):
        history = [buy(1, None, 1), buy(2, None, 2), buy(3, None, 3)]
        result = recommend({"menu": MENU, "history": history, "context": {"viewed": [1]}})
        self.assertEqual(result["items"][1]["menuItemId"], 3)

    def test_temporal_holdout(self):
        # The newest basket would make 4 the top seller if leaked into training.
        history = [buy(5, None, 4, 100)] + [buy(i, None, 1) for i in range(1, 5)]
        result = recommend({"menu": MENU, "history": history, "limit": 1})
        self.assertEqual(result["items"][0]["menuItemId"], 4)
        self.assertEqual(result["metrics"], dict(samples=1, k=1, recall=0, precision=0))
        history.append(buy(5, None, 1))
        result = recommend({"menu": MENU, "history": history, "limit": 1})
        self.assertEqual(result["metrics"], dict(samples=1, k=1, recall=0.5, precision=1))


class ForecastTests(unittest.TestCase):
    def test_weekly_trend_and_quantities(self):
        def revenue(i):
            return 100000 + 5000 * i + 10000 * (i % 7)

        result = forecast({"series": [day(i, revenue(i)) for i in reversed(range(35))], "days": 14})
        self.assertEqual(result["method"], "sarima")
        self.assertEqual(result["metrics"]["rmse"], 0)
        self.assertEqual(len(result["forecast"]), 14)
        for i, row in enumerate(result["forecast"], 35):
            self.assertEqual(row["date"], day(i, 0)["date"])
            self.assertEqual(row["revenue"], revenue(i))
            self.assertEqual(row["items"], day(i, 0)["items"])
            self.assertEqual(row["ingredients"], day(i, 0)["ingredients"])
            self.assertLessEqual(row["lower"], row["revenue"])
            self.assertLessEqual(row["revenue"], row["upper"])

    def test_zero_and_sparse_series(self):
        result = forecast({"series": [day(0, 30), day(2, 30)]})
        self.assertEqual(result["forecast"][0]["revenue"], 20)
        self.assertIsNone(result["metrics"]["rmse"])
        result = forecast({"series": [day(i, 0) for i in range(10)]})
        self.assertEqual(result["method"], "weekly-naive")
        self.assertIsNone(result["metrics"]["mape"])
        self.assertEqual(result["metrics"]["rmse"], 0)

    def test_one_step_backtest(self):
        result = forecast({"series": [day(i, 100) for i in range(7)] + [day(7, 80)]})
        self.assertEqual(result["metrics"], dict(samples=1, mapeSamples=1, mape=25, rmse=20))

    def test_invalid_input(self):
        bad_series = [[], [day(0, 30)] * 2, [day(0, -1)], [day(0, float("inf"))]]
        for series in bad_series:
            with self.assertRaises(ValueError):
                forecast({"series": series})
        for horizon in (0, True, 31):
            with self.assertRaises(ValueError):
                forecast({"series": [day(0, 5)], "days": horizon})


class HttpTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        cls.thread = threading.Thread(target=cls.server.serve_forever)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()
        cls.thread.join()

    def request(self, path, data=None, status=200):
        conn = http.client.HTTPConnection(*self.server.server_address, timeout=3)
        try:
            if data is None:
                conn.request("GET", path)
            else:
                conn.request("POST", path, json.dumps(data), {"Content-Type": "application/json"})
            response = conn.getresponse()
            self.assertEqual(response.status, status)
            return json.loads(response.read())
        finally:
            conn.close()

    def test_models(self):
        health = self.request("/health")
        self.assertEqual(health["status"], "ok")
        rec = self.request("/recommend", {"menu": MENU})
        self.assertEqual(health["recommendationModel"], rec["modelVersion"])
        pred = self.request("/forecast", {"series": [day(0, 100)]})
        self.assertEqual(health["forecastModel"], pred["modelVersion"])

    def test_invalid_request(self):
        self.request("/recommend", {"menu": MENU, "history": [buy(0, 4, 1)]}, 400)
        self.request("/forecast", {}, 400)
        self.request("/not-found", status=404)
