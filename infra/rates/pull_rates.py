import csv
import hashlib
import html
import io
import json
import os
import sys
import urllib.parse
import urllib.request
from datetime import datetime, timezone

import boto3
from botocore.exceptions import ClientError
from playwright.sync_api import sync_playwright

API_BASE_URL = "https://api.frankfurter.dev/v2/rates"
REQUIRED_FIELDS = ("date", "base", "quote", "rate")


def fetch_rates(base: str, quotes: str) -> list[dict]:
    query = urllib.parse.urlencode({"base": base, "quotes": quotes})
    url = f"{API_BASE_URL}?{query}"
    req = urllib.request.Request(
        url,
        headers={"User-Agent": "fx-markets-v3-rates-puller/1.0"},
    )
    with urllib.request.urlopen(req, timeout=20) as resp:
        data = json.loads(resp.read().decode("utf-8"))

    if not isinstance(data, list) or not data:
        raise RuntimeError(f"Unexpected API payload from {url}: expected non-empty list")

    rows = []
    for item in data:
        if not isinstance(item, dict) or not all(k in item for k in REQUIRED_FIELDS):
            raise RuntimeError(f"Missing required fields in API row: {item!r}")
        float(item["rate"])  # validate numeric rate
        rows.append(
            {
                "date": str(item["date"]),
                "base": str(item["base"]).upper(),
                "quote": str(item["quote"]).upper(),
                "rate": str(item["rate"]),
            }
        )

    rows.sort(key=lambda r: (r["date"], r["base"], r["quote"]))
    return rows


def build_csv_bytes(rows: list[dict]) -> bytes:
    buf = io.StringIO()
    writer = csv.writer(buf, lineterminator="\n")
    writer.writerow(["date", "base", "quote", "rate"])
    for row in rows:
        writer.writerow([row["date"], row["base"], row["quote"], row["rate"]])
    return buf.getvalue().encode("utf-8")


def build_html(rows: list[dict], base: str, generated_utc: str, csv_sha256: str) -> str:
    table_rows = "\n".join(
        "<tr>"
        f"<td>{html.escape(r['date'])}</td>"
        f"<td>{html.escape(r['base'])}/{html.escape(r['quote'])}</td>"
        f"<td class=\"num\">{html.escape(r['rate'])}</td>"
        "</tr>"
        for r in rows
    )
    return f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <title>FX Markets v3 Daily Reference Rates</title>
  <style>
    body {{
      font-family: Arial, sans-serif;
      color: #1f2937;
      margin: 0;
      padding: 24px;
      -webkit-print-color-adjust: exact;
    }}
    h1 {{
      font-size: 20px;
      margin: 0 0 6px;
      color: #0f172a;
    }}
    .meta {{
      font-size: 12px;
      color: #4b5563;
      margin-bottom: 18px;
    }}
    table {{
      width: 100%;
      border-collapse: collapse;
      font-size: 13px;
    }}
    th, td {{
      border: 1px solid #cbd5e1;
      padding: 8px 10px;
      text-align: left;
    }}
    th {{
      background-color: #0f172a;
      color: #ffffff;
    }}
    tr:nth-child(even) td {{
      background-color: #f8fafc;
    }}
    td.num {{
      text-align: right;
      font-variant-numeric: tabular-nums;
    }}
    .footer {{
      margin-top: 16px;
      font-size: 11px;
      color: #64748b;
    }}
  </style>
</head>
<body>
  <h1>FX Markets v3 &mdash; Daily Reference Rates ({html.escape(base)})</h1>
  <div class="meta">
    Generated (UTC): {html.escape(generated_utc)}<br>
    CSV SHA-256: {html.escape(csv_sha256[:16])}...
  </div>
  <table>
    <thead>
      <tr>
        <th>Rate Date</th>
        <th>Currency Pair</th>
        <th style="text-align:right;">Rate</th>
      </tr>
    </thead>
    <tbody>
      {table_rows}
    </tbody>
  </table>
  <div class="footer">
    Source: Frankfurter v2 API (official daily reference rates from central banks and public institutions).
  </div>
</body>
</html>
"""


def render_pdf(html_doc: str, pdf_path: str) -> None:
    with sync_playwright() as p:
        browser = p.chromium.launch(
            headless=True,
            args=["--disable-dev-shm-usage"],
        )
        try:
            page = browser.new_page()
            page.set_content(html_doc, wait_until="networkidle")
            page.pdf(
                path=pdf_path,
                format="A4",
                print_background=True,
                margin={"top": "16mm", "right": "14mm", "bottom": "16mm", "left": "14mm"},
            )
        finally:
            browser.close()


def get_remote_sha256(s3_client, bucket: str, key: str) -> str | None:
    try:
        resp = s3_client.head_object(Bucket=bucket, Key=key)
        return resp.get("Metadata", {}).get("csv-sha256")
    except ClientError as exc:
        code = str(exc.response.get("Error", {}).get("Code", ""))
        if code in ("404", "NoSuchKey", "NotFound"):
            return None
        raise


def main() -> int:
    bucket = os.environ.get("FX_BUCKET", "").strip()
    if not bucket:
        print("ERROR: FX_BUCKET environment variable is required", file=sys.stderr)
        return 1

    region = os.environ.get("AWS_REGION", "ap-south-1").strip()
    base = os.environ.get("FX_BASE", "USD").strip().upper()
    quotes = os.environ.get("FX_QUOTES", "EUR,GBP,JPY,INR,AUD,CAD,CHF,SGD").strip().upper()
    out_dir = os.environ.get("OUT_DIR", "/data").strip()
    force_upload = os.environ.get("FORCE_UPLOAD", "0").strip() == "1"

    os.makedirs(out_dir, exist_ok=True)
    now_utc = datetime.now(timezone.utc)
    generated_utc = now_utc.strftime("%Y-%m-%d %H:%M:%S UTC")
    date_folder = now_utc.strftime("%Y-%m-%d")
    stamp = now_utc.strftime("%Y%m%dT%H%M%SZ")

    rows = fetch_rates(base, quotes)
    csv_bytes = build_csv_bytes(rows)
    csv_sha256 = hashlib.sha256(csv_bytes).hexdigest()

    csv_path = os.path.join(out_dir, "latest.csv")
    pdf_path = os.path.join(out_dir, "latest.pdf")
    with open(csv_path, "wb") as f:
        f.write(csv_bytes)

    print(f"FETCHED_ROWS={len(rows)} BASE={base} CSV_SHA256={csv_sha256}")

    s3 = boto3.client("s3", region_name=region)
    remote_sha256 = get_remote_sha256(s3, bucket, "rates/latest.csv")

    if remote_sha256 == csv_sha256 and not force_upload:
        print(f"UNCHANGED remote csv-sha256 matches {csv_sha256}; skipping S3 upload")
        return 0

    html_doc = build_html(rows, base, generated_utc, csv_sha256)
    render_pdf(html_doc, pdf_path)

    with open(pdf_path, "rb") as f:
        pdf_bytes = f.read()

    metadata = {"csv-sha256": csv_sha256, "source": "frankfurter-v2"}
    uploads = [
        ("rates/latest.csv", csv_bytes, "text/csv; charset=utf-8"),
        ("rates/latest.pdf", pdf_bytes, "application/pdf"),
        (f"rates/history/{date_folder}/rates-{stamp}.csv", csv_bytes, "text/csv; charset=utf-8"),
        (f"rates/history/{date_folder}/rates-{stamp}.pdf", pdf_bytes, "application/pdf"),
    ]
    for key, body, content_type in uploads:
        s3.put_object(
            Bucket=bucket,
            Key=key,
            Body=body,
            ContentType=content_type,
            Metadata=metadata,
        )
        print(f"UPLOADED s3://{bucket}/{key} ({len(body)} bytes)")

    print("RATES_JOB_OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
