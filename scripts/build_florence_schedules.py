#!/usr/bin/env python3
"""
Generates per-stop full-day bus schedule JSON files for Florence urban transit (Autolinee Toscane,
agency_id = "UFI") from the official Regione Toscana GTFS static archive.

Outputs compact files into `<out-dir>/{stopId}.json` for:
  - Every Florence GTFS stop served by UFI routes
  - All canonical hub stops mapped in FlorenceGtfsCatalog.kt (aggregating their member GTFS stops)
plus `<out-dir>/manifest.json` with feed metadata.
"""

from __future__ import annotations

import argparse
import csv
import datetime as dt
import io
import json
import os
import re
import shutil
import sys
import tempfile
import urllib.request
import zipfile
from collections import Counter, defaultdict
from pathlib import Path
from zoneinfo import ZoneInfo

DEFAULT_GTFS_URL = "https://regionetoscana.smartregion.toscana.it/mobility/artifacts/gtfs"
DEFAULT_CATALOG_PATH = (
    "shared/src/commonMain/kotlin/com/fabiocati/firenzebus/shared/data/remote/FlorenceGtfsCatalog.kt"
)
ROME_TZ = ZoneInfo("Europe/Rome")

DAY_MASK_W = 1
DAY_MASK_A = 2
DAY_MASK_U = 4

WEEKDAY_COLS = (
    "monday",
    "tuesday",
    "wednesday",
    "thursday",
    "friday",
    "saturday",
    "sunday",
)


def parse_yyyymmdd(value: str) -> dt.date | None:
    s = value.strip()
    if len(s) != 8 or not s.isdigit():
        return None
    try:
        return dt.date(int(s[0:4]), int(s[4:6]), int(s[6:8]))
    except ValueError:
        return None


def parse_gtfs_minutes(time_str: str) -> int | None:
    s = time_str.strip()
    if not s:
        return None
    parts = s.split(":")
    if len(parts) < 2:
        return None
    try:
        hours = int(parts[0])
        minutes = int(parts[1])
    except ValueError:
        return None
    if hours < 0 or minutes < 0 or minutes >= 60:
        return None
    return (hours * 60 + minutes) % 1440


def route_sort_key(route_short_name: str) -> tuple[int, int, str]:
    m = re.match(r"^(\d+)(.*)$", route_short_name)
    if m:
        return (0, int(m.group(1)), m.group(2))
    return (1, 0, route_short_name)


def load_hub_mapping_from_catalog(catalog_path: Path) -> dict[str, str]:
    """Extracts `gtfsStopId -> hubStopId` from RAW_STOPS_* entries in FlorenceGtfsCatalog.kt."""
    if not catalog_path.is_file():
        print(f"Warning: catalog file not found at {catalog_path}; skipping hub aggregation.", file=sys.stderr)
        return {}

    hub_by_gtfs_id: dict[str, str] = {}
    stop_line_re = re.compile(r"^([^|\s]+)\|[^|]*\|-?\d+(?:\.\d+)?\|-?\d+(?:\.\d+)?\|([A-Z0-9_]+)\s*$")
    with catalog_path.open("r", encoding="utf-8") as f:
        for line in f:
            m = stop_line_re.match(line.strip())
            if m:
                hub_by_gtfs_id[m.group(1)] = m.group(2)
    return hub_by_gtfs_id


def download_gtfs_zip(url: str, dest_path: Path) -> None:
    print(f"Downloading GTFS static archive from {url} ...", flush=True)
    req = urllib.request.Request(
        url,
        headers={"User-Agent": "FirenzeBusScheduleBuilder/1.0 (+https://github.com/FabioCati/FirenzeBus)"},
    )
    downloaded = 0
    next_log = 25 * 1024 * 1024
    with urllib.request.urlopen(req, timeout=180) as resp, dest_path.open("wb") as out:
        while True:
            chunk = resp.read(1024 * 1024)
            if not chunk:
                break
            out.write(chunk)
            downloaded += len(chunk)
            if downloaded >= next_log:
                print(f"  ... {downloaded / (1024 * 1024):.0f} MB downloaded", flush=True)
                next_log += 25 * 1024 * 1024
    size_mb = dest_path.stat().st_size / (1024 * 1024)
    print(f"Downloaded {size_mb:.1f} MB to {dest_path}", flush=True)


def open_csv_in_zip(zf: zipfile.ZipFile, name: str):
    return io.TextIOWrapper(zf.open(name, "r"), encoding="utf-8-sig", newline="")


def pick_representative_date(
    candidates: list[tuple[dt.date, int]],
    today: dt.date,
    lookahead_count: int,
) -> tuple[dt.date, int]:
    """
    Picks the best representative date for a service category (WEEKDAY / SATURDAY / SUNDAY).
    Prefers upcoming dates (>= today) and selects the one with the highest UFI trip count within
    the next `lookahead_count` occurrences to avoid public holidays masquerading as normal weekdays.
    """
    if not candidates:
        raise RuntimeError("No active GTFS service dates found for Florence UFI.")

    candidates_sorted = sorted(candidates, key=lambda x: x[0])
    upcoming = [c for c in candidates_sorted if c[0] >= today]
    pool = upcoming[:lookahead_count] if upcoming else candidates_sorted[-lookahead_count:]
    # Maximize active UFI trips; break ties by choosing the earliest date in the pool.
    best = max(pool, key=lambda item: (item[1], -item[0].toordinal()))
    return best


def build_schedules(
    gtfs_zip_path: Path,
    catalog_path: Path,
    out_dir: Path,
    agency_id: str,
) -> dict:
    hub_by_gtfs_id = load_hub_mapping_from_catalog(catalog_path)
    today_rome = dt.datetime.now(ROME_TZ).date()

    with zipfile.ZipFile(gtfs_zip_path, "r") as zf:
        names = set(zf.namelist())

        # 1. feed_info.txt (optional)
        feed_start = ""
        feed_end = ""
        feed_version = ""
        if "feed_info.txt" in names:
            with open_csv_in_zip(zf, "feed_info.txt") as f:
                reader = csv.DictReader(f)
                row = next(reader, None)
                if row:
                    feed_start = (row.get("feed_start_date") or "").strip()
                    feed_end = (row.get("feed_end_date") or "").strip()
                    feed_version = (row.get("feed_version") or "").strip()

        # 2. routes.txt -> filter agency_id == "UFI"
        ufi_routes: dict[str, str] = {}
        with open_csv_in_zip(zf, "routes.txt") as f:
            reader = csv.DictReader(f)
            for row in reader:
                if (row.get("agency_id") or "").strip() != agency_id:
                    continue
                route_id = (row.get("route_id") or "").strip()
                short_name = (row.get("route_short_name") or "").strip() or route_id
                if route_id:
                    ufi_routes[route_id] = short_name

        if not ufi_routes:
            raise RuntimeError(f"No routes found for agency_id={agency_id!r}")

        # 3. trips.txt -> map trip_id -> (route_short_name, service_id)
        ufi_trips: dict[str, tuple[str, str]] = {}
        trips_per_service: Counter[str] = Counter()
        with open_csv_in_zip(zf, "trips.txt") as f:
            reader = csv.DictReader(f)
            for row in reader:
                route_id = (row.get("route_id") or "").strip()
                short_name = ufi_routes.get(route_id)
                if short_name is None:
                    continue
                trip_id = (row.get("trip_id") or "").strip()
                service_id = (row.get("service_id") or "").strip()
                if trip_id and service_id:
                    ufi_trips[trip_id] = (short_name, service_id)
                    trips_per_service[service_id] += 1

        ufi_service_ids = set(trips_per_service.keys())
        print(f"Found {len(ufi_routes)} {agency_id} routes, {len(ufi_trips)} trips, {len(ufi_service_ids)} services")

        # 4. calendar.txt + calendar_dates.txt -> active UFI services per date
        calendar_rules: list[tuple[str, dt.date, dt.date, tuple[bool, ...]]] = []
        all_dates: set[dt.date] = set()

        if "calendar.txt" in names:
            with open_csv_in_zip(zf, "calendar.txt") as f:
                reader = csv.DictReader(f)
                for row in reader:
                    sid = (row.get("service_id") or "").strip()
                    if sid not in ufi_service_ids:
                        continue
                    sd = parse_yyyymmdd(row.get("start_date") or "")
                    ed = parse_yyyymmdd(row.get("end_date") or "")
                    if not sd or not ed or ed < sd:
                        continue
                    flags = tuple((row.get(col) or "").strip() == "1" for col in WEEKDAY_COLS)
                    if any(flags):
                        calendar_rules.append((sid, sd, ed, flags))
                        cur = sd
                        while cur <= ed:
                            if flags[cur.weekday()]:
                                all_dates.add(cur)
                            cur += dt.timedelta(days=1)

        added_by_date: dict[dt.date, set[str]] = defaultdict(set)
        removed_by_date: dict[dt.date, set[str]] = defaultdict(set)
        if "calendar_dates.txt" in names:
            with open_csv_in_zip(zf, "calendar_dates.txt") as f:
                reader = csv.DictReader(f)
                for row in reader:
                    sid = (row.get("service_id") or "").strip()
                    if sid not in ufi_service_ids:
                        continue
                    d = parse_yyyymmdd(row.get("date") or "")
                    if not d:
                        continue
                    exc = (row.get("exception_type") or "").strip()
                    if exc == "1":
                        added_by_date[d].add(sid)
                        all_dates.add(d)
                    elif exc == "2":
                        removed_by_date[d].add(sid)

        active_services_by_date: dict[dt.date, set[str]] = {}
        weekday_candidates: list[tuple[dt.date, int]] = []
        saturday_candidates: list[tuple[dt.date, int]] = []
        sunday_candidates: list[tuple[dt.date, int]] = []

        for d in sorted(all_dates):
            wd = d.weekday()
            active = set(added_by_date.get(d, ()))
            for sid, sd, ed, flags in calendar_rules:
                if sd <= d <= ed and flags[wd]:
                    active.add(sid)
            active -= removed_by_date.get(d, set())
            if not active:
                continue
            trip_count = sum(trips_per_service[sid] for sid in active)
            if trip_count <= 0:
                continue
            active_services_by_date[d] = active
            if wd < 5:
                weekday_candidates.append((d, trip_count))
            elif wd == 5:
                saturday_candidates.append((d, trip_count))
            else:
                sunday_candidates.append((d, trip_count))

        rep_w_date, rep_w_trips = pick_representative_date(weekday_candidates, today_rome, lookahead_count=7)
        rep_a_date, rep_a_trips = pick_representative_date(saturday_candidates, today_rome, lookahead_count=2)
        rep_u_date, rep_u_trips = pick_representative_date(sunday_candidates, today_rome, lookahead_count=2)

        services_w = active_services_by_date[rep_w_date]
        services_a = active_services_by_date[rep_a_date]
        services_u = active_services_by_date[rep_u_date]

        print(
            f"Representative dates -> "
            f"WEEKDAY: {rep_w_date} ({rep_w_trips} trips), "
            f"SATURDAY: {rep_a_date} ({rep_a_trips} trips), "
            f"SUNDAY: {rep_u_date} ({rep_u_trips} trips)"
        )

        # Build fast lookup: trip_id -> (route_short_name, bitmask of active day categories)
        trip_day_info: dict[str, tuple[str, int]] = {}
        for trip_id, (short_name, sid) in ufi_trips.items():
            mask = 0
            if sid in services_w:
                mask |= DAY_MASK_W
            if sid in services_a:
                mask |= DAY_MASK_A
            if sid in services_u:
                mask |= DAY_MASK_U
            if mask:
                trip_day_info[trip_id] = (short_name, mask)

        # 5. Stream stop_times.txt using raw csv.reader for speed & low RAM
        # schedules[stop_id][day_key][route_short_name] = set[minute_of_day]
        schedules: dict[str, dict[str, dict[str, set[int]]]] = defaultdict(
            lambda: {"w": defaultdict(set), "a": defaultdict(set), "u": defaultdict(set)}
        )

        matched_rows = 0
        with open_csv_in_zip(zf, "stop_times.txt") as f:
            reader = csv.reader(f)
            header = next(reader, None)
            if not header:
                raise RuntimeError("Empty stop_times.txt")
            col_idx = {col.strip(): idx for idx, col in enumerate(header)}
            idx_trip = col_idx["trip_id"]
            idx_stop = col_idx["stop_id"]
            idx_dep = col_idx.get("departure_time", -1)
            idx_arr = col_idx.get("arrival_time", -1)
            min_len = max(idx_trip, idx_stop, idx_dep, idx_arr) + 1

            for row in reader:
                if len(row) < min_len:
                    continue
                info = trip_day_info.get(row[idx_trip])
                if info is None:
                    continue
                stop_id = row[idx_stop].strip()
                if not stop_id:
                    continue
                time_raw = row[idx_dep] if idx_dep >= 0 and row[idx_dep] else (row[idx_arr] if idx_arr >= 0 else "")
                mins = parse_gtfs_minutes(time_raw)
                if mins is None:
                    continue

                short_name, mask = info
                matched_rows += 1

                stop_entry = schedules[stop_id]
                if mask & DAY_MASK_W:
                    stop_entry["w"][short_name].add(mins)
                if mask & DAY_MASK_A:
                    stop_entry["a"][short_name].add(mins)
                if mask & DAY_MASK_U:
                    stop_entry["u"][short_name].add(mins)

                hub_id = hub_by_gtfs_id.get(stop_id)
                if hub_id:
                    hub_entry = schedules[hub_id]
                    if mask & DAY_MASK_W:
                        hub_entry["w"][short_name].add(mins)
                    if mask & DAY_MASK_A:
                        hub_entry["a"][short_name].add(mins)
                    if mask & DAY_MASK_U:
                        hub_entry["u"][short_name].add(mins)

        print(f"Processed {matched_rows} UFI stop_times rows across {len(schedules)} stops (including hubs)")

    # 6. Write compact per-stop JSON files
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)

    generated_date = today_rome.isoformat()
    hub_ids = set(hub_by_gtfs_id.values())
    written_stops = 0
    written_hubs = 0
    total_bytes = 0

    for stop_id, day_map in sorted(schedules.items()):
        # Ensure stop_id is safe as a filename
        if "/" in stop_id or "\\" in stop_id or ".." in stop_id:
            continue
        payload: dict = {"s": stop_id, "g": generated_date}
        has_any = False
        for key in ("w", "a", "u"):
            route_dict = day_map[key]
            if not route_dict:
                continue
            serialized_routes = {
                route: sorted(minutes_set)
                for route, minutes_set in sorted(route_dict.items(), key=lambda kv: route_sort_key(kv[0]))
                if minutes_set
            }
            if serialized_routes:
                payload[key] = serialized_routes
                has_any = True

        if not has_any:
            continue

        encoded = json.dumps(payload, separators=(",", ":"), ensure_ascii=False).encode("utf-8")
        (out_dir / f"{stop_id}.json").write_bytes(encoded)
        total_bytes += len(encoded)
        written_stops += 1
        if stop_id in hub_ids:
            written_hubs += 1

    manifest = {
        "generatedAt": dt.datetime.now(dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "generatedDate": generated_date,
        "agencyId": agency_id,
        "feedStartDate": feed_start,
        "feedEndDate": feed_end,
        "feedVersion": feed_version,
        "dates": {
            "w": rep_w_date.isoformat(),
            "a": rep_a_date.isoformat(),
            "u": rep_u_date.isoformat(),
        },
        "tripCounts": {
            "w": rep_w_trips,
            "a": rep_a_trips,
            "u": rep_u_trips,
        },
        "stopCount": written_stops,
        "hubCount": written_hubs,
        "totalBytes": total_bytes,
    }
    (out_dir / "manifest.json").write_text(
        json.dumps(manifest, indent=2, ensure_ascii=False) + "\n",
        encoding="utf-8",
    )
    print(
        f"Wrote {written_stops} stop files ({written_hubs} hubs), "
        f"total {total_bytes / (1024 * 1024):.2f} MB into {out_dir}"
    )
    return manifest


def main() -> int:
    parser = argparse.ArgumentParser(description="Build Florence per-stop GTFS schedule JSON files.")
    parser.add_argument("--gtfs-url", default=DEFAULT_GTFS_URL, help="GTFS static ZIP URL")
    parser.add_argument("--gtfs-zip", default="", help="Optional local GTFS ZIP path (skips download)")
    parser.add_argument("--catalog", default=DEFAULT_CATALOG_PATH, help="Path to FlorenceGtfsCatalog.kt")
    parser.add_argument("--out-dir", default="site/schedules", help="Output directory for per-stop JSON files")
    parser.add_argument("--agency-id", default="UFI", help="GTFS agency_id to filter (default: UFI)")
    args = parser.parse_args()

    catalog_path = Path(args.catalog)
    out_dir = Path(args.out_dir)

    if args.gtfs_zip:
        gtfs_zip_path = Path(args.gtfs_zip)
        if not gtfs_zip_path.is_file():
            print(f"Error: local GTFS zip not found: {gtfs_zip_path}", file=sys.stderr)
            return 1
        build_schedules(gtfs_zip_path, catalog_path, out_dir, args.agency_id)
    else:
        with tempfile.TemporaryDirectory(prefix="firenzebus_gtfs_") as tmpdir:
            zip_path = Path(tmpdir) / "gtfs.zip"
            download_gtfs_zip(args.gtfs_url, zip_path)
            build_schedules(zip_path, catalog_path, out_dir, args.agency_id)

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
