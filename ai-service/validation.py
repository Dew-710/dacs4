import math


def require(condition, message):
    if not condition:
        raise ValueError(message)


def count(value, name, maximum=2**63 - 1):
    require(type(value) is int and 1 <= value <= maximum, f"invalid {name}")
    return value


def number(value):
    require(type(value) in (float, int) and 0 <= value <= 10**15 and math.isfinite(value),
            "expected finite, non-negative amount")
    return float(value)


def rows(data, key, maximum):
    values = data.get(key, [])
    require(isinstance(values, list) and len(values) <= maximum and
            all(isinstance(row, dict) for row in values), f"invalid {key}")
    return values
