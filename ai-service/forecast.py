"""Daily demand forecasting with weekly seasonal differencing."""

from datetime import date, timedelta
from math import sqrt
from statistics import fmean, linear_regression, pstdev

from validation import count, number, require, rows

VERSION = "sarima-100-010-7-v1"
GROUPS = ("items", "ingredients")


def series_from(data):
    daily = {}
    keys = {group: set() for group in GROUPS}
    for row in rows(data, "series", 1095):
        require(isinstance(row.get("date"), str), "missing date")
        day = date.fromisoformat(row["date"])
        require(day not in daily, "duplicate date")
        entry = {"revenue": number(row.get("revenue"))}
        for group in GROUPS:
            values = row.get(group, {})
            require(isinstance(values, dict), f"invalid {group}")
            for key, value in values.items():
                require(key.isdecimal() and len(key) <= 19, f"invalid {group} id")
                entry[group, key] = number(value)
                keys[group].add(key)
            require(len(keys[group]) <= 500, f"too many {group}")
        daily[day] = entry
    require(daily, "series must contain at least one date")
    start, end = min(daily), max(daily)
    span = (end - start).days + 1
    require(span <= 1095, "series too long")
    days = [daily.get(start + timedelta(days=i), {}) for i in range(span)]
    return end, days, keys


def predict(values, horizon):
    if len(values) < 7:
        return [fmean(values)] * horizon
    if len(values) < 14:
        return [values[-7 + i % 7] for i in range(horizon)]

    # z[t] = y[t] - y[t-7]. Fit z[t] = a + b*z[t-1] + error by least squares.
    diffs = [y - previous for y, previous in zip(values[7:], values)]
    if min(diffs[:-1]) == max(diffs[:-1]):
        slope = 0.0
    else:
        slope = linear_regression(diffs[:-1], diffs[1:]).slope
        slope = min(0.95, max(-0.95, slope))
    intercept = fmean(diffs[1:]) - slope * fmean(diffs[:-1])
    output = values[-7:]
    delta = diffs[-1]
    for i in range(horizon):
        delta = intercept + slope * delta
        output.append(max(0.0, output[i] + delta))
    return output[7:]


def evaluate(values):
    # Rolling-origin evaluation with up to 14 one-day-ahead errors.
    errors, relative = [], []
    for cut in range(max(7, len(values) - 14), len(values)):
        actual = values[cut]
        err = predict(values[:cut], 1)[0] - actual
        errors.append(err * err)
        if actual:
            relative.append(abs(err) / actual)
    rmse = sqrt(fmean(errors)) if errors else None
    metrics = dict(samples=len(errors), mapeSamples=len(relative),
                   mape=round(100 * fmean(relative), 2) if relative else None,
                   rmse=round(rmse, 2) if errors else None)
    return metrics, rmse if errors else pstdev(values)


def forecast(data):
    horizon = count(data.get("days", 7), "days", 30)
    end, days, keys = series_from(data)
    require((date.max - end).days >= horizon, "date overflow")
    values = [row.get("revenue", 0.0) for row in days]
    metrics, scale = evaluate(values)
    future = []
    for i, y in enumerate(predict(values, horizon), 1):
        radius = 1.96 * scale * sqrt(i)
        future.append(dict(date=(end + timedelta(days=i)).isoformat(),
                           revenue=round(y), lower=max(0, round(y - radius)),
                           upper=round(y + radius), items={}, ingredients={}))
    for group in GROUPS:
        for key in sorted(keys[group]):
            history = [row.get((group, key), 0.0) for row in days]
            for row, y in zip(future, predict(history, horizon)):
                row[group][key] = round(y, 3)
    method = "mean" if len(days) < 7 else "weekly-naive" if len(days) < 14 else "sarima"
    return dict(modelVersion=VERSION, method=method, forecast=future, metrics=metrics)
