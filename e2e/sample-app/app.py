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
TEMPO = os.environ.get("TEMPO_OTLP", "http://tempo:4318").rstrip("/")
TRACE_ID = os.environ.get("TRACE_ID", "4bf92f3577b34da6a3ce929d0e0e4736")
SPAN_ID = "00f067aa0ba902b7"
PORT = int(os.environ.get("PORT", "8080"))

ok_count = 120
err_count = 48


def post(url: str, payload: dict, content_type: str = "application/json") -> None:
    data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(url, data=data, headers={"Content-Type": content_type})
    try:
        urllib.request.urlopen(req, timeout=5).read()
    except Exception:
        pass


def push_loki() -> None:
    now_ns = str(time.time_ns())
    post(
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


def push_trace() -> None:
    start = time.time_ns() - 2_400_000_000
    end = time.time_ns()
    post(
        TEMPO + "/v1/traces",
        {
            "resourceSpans": [
                {
                    "resource": {
                        "attributes": [
                            {"key": "service.name", "value": {"stringValue": "checkout-api"}}
                        ]
                    },
                    "scopeSpans": [
                        {
                            "scope": {"name": "lumencart.checkout"},
                            "spans": [
                                {
                                    "traceId": TRACE_ID,
                                    "spanId": SPAN_ID,
                                    "name": "POST /checkout",
                                    "kind": 2,
                                    "startTimeUnixNano": str(start),
                                    "endTimeUnixNano": str(end),
                                    "status": {"code": 2, "message": "RedisTimeoutException"},
                                    "attributes": [
                                        {"key": "http.status_code", "value": {"intValue": "500"}},
                                        {"key": "error", "value": {"boolValue": True}},
                                    ],
                                }
                            ],
                        }
                    ],
                }
            ]
        },
    )


def loop() -> None:
    while True:
        push_loki()
        push_trace()
        time.sleep(5)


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
