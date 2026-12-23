"""Internal HTTP API for the restaurant demo."""

import json
import logging
import os
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import forecast
import recommend


class Handler(BaseHTTPRequestHandler):
    timeout = 10

    def respond(self, result, status=200):
        body = json.dumps(result, allow_nan=False, separators=(",", ":")).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path == "/health":
            self.respond(dict(status="ok", recommendationModel=recommend.VERSION,
                              forecastModel=forecast.VERSION))
        else:
            self.respond({"error": "unknown endpoint"}, 404)

    def do_POST(self):
        handle = {"/recommend": recommend.recommend, "/forecast": forecast.forecast}.get(self.path)
        if not handle:
            self.respond({"error": "unknown endpoint"}, 404)
            return
        try:
            size = int(self.headers.get("Content-Length", "0"))
            if size > 8 * 1024**2:
                self.respond({"error": "payload too large"}, 413)
                return
            if size <= 0:
                raise ValueError("expected Content-Length")
            request = json.loads(self.rfile.read(size))
            if not isinstance(request, dict):
                raise ValueError("expected JSON object")
            result = handle(request)
        except (ValueError, OverflowError, RecursionError) as exc:
            self.respond({"error": str(exc)}, 400)
        except Exception:
            logging.exception("Failed to evaluate model")
            self.respond({"error": "model failure"}, 500)
        else:
            self.respond(result)


if __name__ == "__main__":
    address = os.getenv("HOST", "127.0.0.1"), int(os.getenv("PORT", "8000"))
    with ThreadingHTTPServer(address, Handler) as server:
        print(f"AI service http://{address[0]}:{address[1]}", flush=True)
        server.serve_forever()
