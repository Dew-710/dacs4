"""Item-based collaborative filtering with category, price and popularity signals."""

from collections import Counter, defaultdict
from functools import lru_cache
from math import log1p, sqrt
from statistics import fmean

from validation import count, number, require, rows

VERSION = "item-cosine-content-v1"


def customer(value):
    require(value is None or type(value) in (int, str), "invalid customerId")
    return value


class Ranker:
    def __init__(self, menu, orders):
        self.menu = menu
        self.customers = defaultdict(Counter)
        popularity = Counter()
        vectors = defaultdict(Counter)
        for order_id, (user, basket) in orders:
            # Each anonymous basket represents a separate visitor.
            key = ("order", order_id) if user is None else ("user", user)
            for item, quantity in basket.items():
                vectors[item][key] += quantity
                popularity[item] += quantity
                if user is not None:
                    self.customers[user][item] += quantity

        scale = log1p(max(popularity.values(), default=1))
        self.popularity = {i: log1p(popularity[i]) / scale for i in menu}
        self.normalized = {}
        for item, vector in vectors.items():
            norm = sqrt(sum(v * v for v in vector.values()))
            self.normalized[item] = {key: v / norm for key, v in vector.items()}

        # Keep the cache local to a single dataset and request.
        self.similarity = lru_cache(maxsize=16384)(self._similarity)

    def _similarity(self, source, target):
        if source == target:
            return 0.65
        a, b = self.normalized.get(source, {}), self.normalized.get(target, {})
        if len(a) > len(b):
            a, b = b, a
        cosine = sum(v * b.get(key, 0) for key, v in a.items())
        category_a, price_a = self.menu[source]
        category_b, price_b = self.menu[target]
        proximity = 1 - abs(price_a - price_b) / max(price_a, price_b, 1)
        return 0.55 * cosine + 0.35 * (category_a == category_b) + 0.10 * proximity

    def rank(self, user, viewed, limit):
        preferences = Counter({item: log1p(q) for item, q in self.customers.get(user, {}).items()})
        for item in viewed[-10:]:
            if item in self.menu:
                preferences[item] += 1.5
        profile = preferences.most_common(10)
        total = sum(weight for _, weight in profile)

        def score(item):
            popularity = self.popularity[item]
            if not profile:
                return popularity
            relevance = sum(weight * self.similarity(source, item) for source, weight in profile)
            return 0.8 * relevance / total + 0.2 * popularity

        scores = [(i, round(score(i), 6)) for i in self.menu]
        return sorted(scores, key=lambda entry: (-entry[1], entry[0]))[:limit]


def evaluate(menu, orders, k):
    # Reserve the newest orders for evaluation. Never split a basket.
    held_out = min(50, len(orders) // 5)
    metrics = dict(k=k, samples=held_out, precision=None, recall=None)
    if held_out:
        model = Ranker(menu, orders[:-held_out])
        precision, recall = [], []
        for _, (user, basket) in orders[-held_out:]:
            predicted = {i for i, _ in model.rank(user, [], k)}
            hits = len(predicted.intersection(basket))
            precision.append(hits / len(predicted))
            recall.append(hits / len(basket))
        metrics.update(precision=round(fmean(precision), 6), recall=round(fmean(recall), 6))
    return metrics


def recommend(data):
    user = customer(data.get("customerId"))
    context = data.get("context") or {}
    require(isinstance(context, dict), "invalid context")
    viewed = context.get("viewed", [])
    require(isinstance(viewed, list) and all(type(i) is int for i in viewed), "invalid viewed")
    limit = count(data.get("limit", data.get("topN", 4)), "limit", 30)
    menu = {}
    for row in rows(data, "menu", 500):
        item = count(row.get("id"), "menu id")
        require(item not in menu, "duplicate menu id")
        menu[item] = (row.get("category"), number(row.get("price")))

    baskets = {}
    for row in rows(data, "history", 50000):
        item = count(row.get("menuItemId"), "menuItemId")
        if item not in menu:
            continue
        order_id = count(row.get("orderId"), "orderId")
        buyer = customer(row.get("customerId"))
        owner, basket = baskets.setdefault(order_id, (buyer, Counter()))
        require(owner == buyer, "inconsistent customerId for order")
        basket[item] += count(row.get("quantity", 1), "quantity", 1000000)
    orders = sorted(baskets.items())
    ranked = Ranker(menu, orders).rank(user, viewed, limit)
    return {
        "modelVersion": VERSION,
        "items": [{"menuItemId": item, "score": score} for item, score in ranked],
        "metrics": evaluate(menu, orders, min(limit, len(menu))),
    }
