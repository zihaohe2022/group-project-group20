# Backend load/stress test

Run the API locally with OpenAI disabled, then run Locust headlessly so the raw CSV output can be linked from the final report.

```bash
cd fitfuel_placeholder/backend
python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

In another terminal:

```bash
cd fitfuel_placeholder/backend
locust -f load_test/locustfile.py --headless -u 50 -r 10 -t 60s \
  --host http://127.0.0.1:8000 --csv load_test/results/load --html load_test/results/report.html
```

Suggested Table 2 metrics: request count, failure rate, median response time, p95 response time, and requests/second. Keep the generated CSV/HTML files as raw evidence.
