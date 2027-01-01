#!/usr/bin/env python3
"""Invented checkout-api sample that emits Prometheus metrics, Loki logs, and Tempo traces."""
from __future__ import annotations

import json
import os
import threading
import time
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

LOKI = os.environ.get("LOKI_URL", "http://loki:3100").rstrip("/")
PORT = int(os.environ.get("PORT", "8080"))

ok_count = 120
err_count = 48


def post(url: str, payload: dict, content_type: str = "application/json") -> bool:
    data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers={"Content-Type": content_type})
    try:
        urllib.request.urlopen(req, timeout=5).read()
        return True
    except Exception:
        return False


def push_loki() -> bool:
    now_ns = str(time.time_ns())
    return post(
        LOKI + "/loki/api/v1/push",
        {
            "streams": [
                {
                    "stream": {"service": "checkout-api", "job": "checkout-api"},
                    "values": [
                        [now_ns, "ERROR RedisTimeoutException: timeout waiting for idle object after checkout-api 2.14.0 deploy"],
                        [str(int(now_ns) + 1), "WARN checkout-api p99 latency 2400ms after Redis pool maxTotal dropped from 50 to 8"],
                    ],
                }
            ]
        },
    )


def loop() -> None:
    # Push one fixed pair of log lines. The checkout trace is seeded once by
    # ScenarioSeeder at the incident error time. Posting the same trace id here
    # made Tempo merge both spans and report a duration of tens of minutes.
    for _ in range(40):
        if push_loki():
            return
        time.sleep(1)


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt: str, *args) -> None:
        return

    def do_GET(self) -> None:
        global ok_count, err_count
        if self.path.startswith("/metrics"):
            ok_count += 4
            err_count += 3
            body = (
                "# HELP http_requests_total Checkout requests\n"
                "# TYPE http_requests_total counter\n"
                f'http_requests_total{{service="checkout-api",code="200"}} {ok_count}\n'
                f'http_requests_total{{service="checkout-api",code="500"}} {err_count}\n'
                "# HELP checkout_latency_ms Checkout p99 latency\n"
                "# TYPE checkout_latency_ms gauge\n"
                'checkout_latency_ms{service="checkout-api"} 2400\n'
            ).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/plain; version=0.0.4")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        body = b"checkout-api e2e sample\n"
        self.send_response(200)
        self.send_header("Content-Type", "text/plain")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    threading.Thread(target=loop, daemon=True).start()
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
