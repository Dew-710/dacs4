"""Offline, repeatable smoke benchmark on synthetic orders. No production data."""

from collections import Counter
from datetime import date, timedelta
from random import Random
from statistics import fmean, median
from math import sqrt
from time import perf_counter

from forecast import forecast
from recommend import recommend


def dataset():
    rng = Random(24)
    menu = [dict(id=i, category=i % 4, price=20000 + i * 3000) for i in range(1, 21)]
    history, series = [], []
    order_id = 0
    for d in range(84):
        day = date(2026, 1, 5) + timedelta(days=d)
        visits = 30 + d // 10 + (15 if day.weekday() >= 5 else 0) + rng.randint(-4, 4)
        counts = Counter()
        for _ in range(visits):
            order_id += 1
            user = rng.randint(1, 80) if rng.random() > 0.25 else None
            group = user % 4 if user and rng.random() < 0.8 else rng.randrange(4)
            for item in rng.sample([row["id"] for row in menu if row["category"] == group], 2):
                counts[str(item)] += 1
                history.append(dict(orderId=order_id, customerId=user, menuItemId=item, quantity=1))
        revenue = sum(row["price"] * counts[str(row["id"])] for row in menu)
        series.append(dict(date=day.isoformat(), revenue=revenue, items=counts,
                           ingredients={"1": counts["1"] * 0.25}))
    return dict(menu=menu, history=history, customerId=7), dict(series=series, days=7)


def benchmark(model, data):
    durations = []
    for _ in range(15):
        start = perf_counter()
        result = model(data)
        durations.append(1000 * (perf_counter() - start))
    print(result["modelVersion"], result["metrics"], f"median={median(durations):.2f} ms")


def baselines(rec, pred):
    # The last 100 rows are 50 two-item baskets, as generated in dataset().
    history = rec["history"]
    popularity = Counter(row["menuItemId"] for row in history[:-100])
    top = set(sorted(popularity, key=lambda i: (-popularity[i], i))[:4])
    hits = sum(row["menuItemId"] in top for row in history[-100:])
    print("popular", dict(k=4, samples=50, precision=hits / 200, recall=hits / 100))
    y = [day["revenue"] for day in pred["series"]]
    errors = [y[i] - y[i - 7] for i in range(-14, 0)]
    mape = fmean(abs(err) / actual for err, actual in zip(errors, y[-14:])) * 100
    rmse = sqrt(fmean(err ** 2 for err in errors))
    print("weekly-naive", dict(samples=14, mape=round(mape, 2), rmse=round(rmse, 2)))


if __name__ == "__main__":
    rec, pred = dataset()
    print(f'{len(rec["history"]) // 2} orders, {len(pred["series"])} days')
    benchmark(recommend, rec)
    benchmark(forecast, pred)
    baselines(rec, pred)
