#!/usr/bin/env python3
"""抓取华语流行（mandopop / cantopop）录音元数据。

数据源：MusicBrainz Web Service v2（核心数据 CC0）。
约束：遵守 1 req/s 的速率限制；必须带可识别 User-Agent；只取元数据，不下载音频。

用法：
    python3 tools/fetch_cpop.py --out data/cpop --target 120
    python3 tools/fetch_cpop.py --out data/cpop --check
"""

from __future__ import annotations

import argparse
import csv
import json
import re
import sys
import time
import subprocess
import tempfile
import urllib.parse
from datetime import datetime, timezone
from pathlib import Path

API = "https://musicbrainz.org/ws/2/recording"
USER_AGENT = "ShiyinDatasetBot/1.0 (+https://gitee.com/have-a-cup-of-java11/shiyin)"
MIN_DELAY_SEC = 1.5
MIN_DURATION_MS = 60_000
MAX_DURATION_MS = 600_000
PER_ARTIST_CAP = 30
PAGE_SIZE = 10

# (检索名, 简体, 繁体, 区域, 时代标签)
ARTISTS = [
    ("Jay Chou", "周杰伦", "周杰倫", "台湾", "2000s-2020s"),
    ("JJ Lin", "林俊杰", "林俊傑", "新加坡/台湾", "2000s-2020s"),
    ("Xu Song", "许嵩", "許嵩", "大陆", "2010s-2020s"),
    ("Jason Zhang", "张杰", "張杰", "大陆", "2000s-2020s"),
]


def http_get_json(url: str, retries: int = 5) -> dict:
    """用 curl 取数：本机 Python 的 TLS 经代理会 UNEXPECTED_EOF，curl 稳定。

    注意不能用 `curl -i`：本机代理会先回一段 "200 Connection Established" 头，
    会把真正的响应头切走。这里只取 body + HTTP 状态码。
    """
    last_error: Exception | None = None
    for attempt in range(1, retries + 1):
        with tempfile.NamedTemporaryFile(suffix=".json", delete=False) as tmp:
            body_path = Path(tmp.name)

        try:
            completed = subprocess.run(
                [
                    "curl", "-sS", "--http1.1", "--max-time", "60",
                    "-H", f"User-Agent: {USER_AGENT}",
                    "-H", "Accept: application/json",
                    "-o", str(body_path),
                    "-w", "%{http_code}",
                    url,
                ],
                capture_output=True,
                text=True,
            )
            status = int((completed.stdout or "0").strip() or 0)
            body = body_path.read_text(encoding="utf-8", errors="replace") if body_path.exists() else ""

            if completed.returncode == 0 and status == 200 and body.strip():
                try:
                    return json.loads(body)
                except json.JSONDecodeError as error:
                    last_error = error
            else:
                last_error = RuntimeError(
                    f"http={status} rc={completed.returncode} err={(completed.stderr or '').strip()[:100]}"
                )
        finally:
            body_path.unlink(missing_ok=True)

        if attempt == retries:
            break

        # 503/429 是限流：退避更久；其它错误按尝试次数线性退避
        wait = 5 * attempt if status in (429, 503) else 2 * attempt
        print(f"  ! HTTP {status or 'n/a'}，{wait}s 后重试 {attempt}/{retries}", file=sys.stderr)
        time.sleep(wait)

    raise RuntimeError(f"请求最终失败: {url}") from last_error


def norm(text: str) -> str:
    return re.sub(r"[\s\-_'’·,，.。()（）]", "", text).lower()


def credit_names(recording: dict) -> list[str]:
    """返回去重后的署名，保持原始顺序（credit 名与 artist 名常常重复）。"""
    names: list[str] = []
    seen: set[str] = set()
    for credit in recording.get("artist-credit") or []:
        if not isinstance(credit, dict):
            continue
        artist = credit.get("artist") or {}
        # 以 artist MBID 去重：简繁两种写法（周杰伦 / 周杰倫）指向同一个 MBID
        key = artist.get("id") or norm(credit.get("name") or "")
        if not key or key in seen:
            continue
        seen.add(key)
        name = credit.get("name") or artist.get("name")
        if name:
            names.append(name)
    return names


def matches_artist(recording: dict, latin: str, simplified: str, traditional: str) -> bool:
    wanted = {norm(latin), norm(simplified), norm(traditional)}
    return any(norm(name) in wanted for name in credit_names(recording))


NON_STUDIO_MARKERS = (
    "live", "remix", "karaoke", "instrumental", "demo",
    "現場", "现场", "演唱會", "演唱会", "巡迴", "巡回",
    "伴奏", "纯音乐", "純音樂",
)


def version_type(recording: dict) -> str:
    """区分录音室版与现场/混音/伴奏：版本标记也看专辑名（如「歌手2017 Live」）。"""
    release_titles = " ".join(r.get("title", "") for r in recording.get("releases") or [])
    text = f"{recording.get('title', '')} {recording.get('disambiguation') or ''} {release_titles}".lower()
    for marker in NON_STUDIO_MARKERS:
        if marker in text:
            return marker
    return "studio"


def pick_release(recording: dict) -> dict | None:
    releases = recording.get("releases") or []
    if not releases:
        return None
    official = [r for r in releases if r.get("status") == "Official"]
    return (official or releases)[0]


def normalize(recording: dict, query: str, fetched_at: str) -> dict:
    release = pick_release(recording) or {}
    credits = credit_names(recording)
    artist = credits[0] if credits else ""
    return {
        "id": f"mb:{recording['id']}",
        "title": recording.get("title", "").strip(),
        "artist": artist,
        "artist_credit": " & ".join(credits),
        "artist_mbid": ((recording.get("artist-credit") or [{}])[0].get("artist") or {}).get("id", ""),
        "duration_sec": round(recording["length"] / 1000) if recording.get("length") else None,
        "first_release_date": recording.get("first-release-date") or release.get("date") or "",
        "release_title": release.get("title", ""),
        "release_mbid": release.get("id", ""),
        "disambiguation": recording.get("disambiguation") or "",
        "version_type": version_type(recording),
        "isrc": (recording.get("isrcs") or [""])[0],
        "source": "musicbrainz",
        "source_url": f"https://musicbrainz.org/recording/{recording['id']}",
        "release_url": f"https://musicbrainz.org/release/{release['id']}" if release.get("id") else "",
        "source_query": query,
        "source_score": recording.get("score"),
        "fetched_at": fetched_at,
        "license": "CC0-1.0 (MusicBrainz core data)",
    }


def collect(target: int, out_dir: Path) -> dict:
    fetched_at = datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    raw_dir = out_dir / "raw"
    raw_dir.mkdir(parents=True, exist_ok=True)

    songs: list[dict] = []
    seen_ids: set[str] = set()
    seen_pairs: set[tuple[str, str]] = set()
    per_artist: dict[str, int] = {}
    log: list[dict] = []

    for latin, simplified, traditional, region, era in ARTISTS:
        if len(songs) >= target:
            break

        # MusicBrainz 的华语条目多用繁体登记，用繁体名检索召回率最高；
        # 繁体查不到时再退回拉丁名。
        candidate_queries = [f'artist:"{traditional}"']
        if latin.lower() != traditional.lower():
            candidate_queries.append(f'artist:"{latin}"')

        print(f"→ {simplified} ({traditional} / {latin})")

        pool: dict[str, dict] = {}
        for query in candidate_queries:
            offset = 0
            while offset < 60 and len(pool) < PER_ARTIST_CAP * 3:
                params = urllib.parse.urlencode(
                    {"query": query, "fmt": "json", "limit": PAGE_SIZE, "offset": offset}
                )
                try:
                    payload = http_get_json(f"{API}?{params}")
                except RuntimeError as error:
                    # 深分页偶尔会超时/被限流：保留已抓到的数据，跳过剩余页
                    print(f"  ! 跳过 offset={offset}：{error}", file=sys.stderr)
                    break
                time.sleep(MIN_DELAY_SEC)

                slug = re.sub(r"[^a-z0-9]+", "_", latin.lower()).strip("_")
                (raw_dir / f"mb_{slug}_{offset // PAGE_SIZE}.json").write_text(
                    json.dumps(payload, ensure_ascii=False, indent=1) + "\n", encoding="utf-8"
                )

                recordings = payload.get("recordings") or []
                log.append(
                    {
                        "artist": simplified,
                        "query": query,
                        "offset": offset,
                        "endpoint": API,
                        "requested_at": fetched_at,
                        "returned": len(recordings),
                        "total_matches": payload.get("count"),
                    }
                )
                if not recordings:
                    break

                for recording in recordings:
                    if not matches_artist(recording, latin, simplified, traditional):
                        continue
                    length = recording.get("length")
                    if not length or not (MIN_DURATION_MS <= length <= MAX_DURATION_MS):
                        continue
                    if not recording.get("title", "").strip() or recording.get("video") is True:
                        continue
                    if recording["id"] not in pool:
                        recording["_query"] = query
                        pool[recording["id"]] = recording

                offset += PAGE_SIZE

            # 录音室版本已够用就不再翻页
            studio_count = sum(1 for r in pool.values() if version_type(r) == "studio")
            if studio_count >= PER_ARTIST_CAP:
                break

        # 录音室优先，其次按匹配度与是否有发行日期
        ordered = sorted(
            pool.values(),
            key=lambda r: (
                0 if version_type(r) == "studio" else 1,
                -(r.get("score") or 0),
                0 if r.get("first-release-date") else 1,
                r.get("title", ""),
            ),
        )

        taken = 0
        for recording in ordered:
            if taken >= PER_ARTIST_CAP or len(songs) >= target:
                break
            mbid = recording["id"]
            credits = credit_names(recording)
            pair = (norm(recording.get("title", "")), norm(credits[0] if credits else ""))
            if mbid in seen_ids or pair in seen_pairs:
                continue
            seen_ids.add(mbid)
            seen_pairs.add(pair)

            song = normalize(recording, recording.get("_query", candidate_queries[0]), fetched_at)
            song["artist_region"] = region
            song["artist_era"] = era
            song["artist_name_zh"] = simplified
            songs.append(song)
            taken += 1

        per_artist[simplified] = taken
        print(f"  采用 {taken} 条（累计 {len(songs)}）")

    dataset = {
        "dataset": "shiyin-cpop-sample",
        "version": 1,
        "generated_at": fetched_at,
        "scope": {
            "language": ["华语流行", "国语 / 粤语"],
            "genres": ["mandopop", "cantopop"],
            "artists": [a[1] for a in ARTISTS],
            "target_count": target,
            "actual_count": len(songs),
        },
        "criteria": {
            "duration": f"{MIN_DURATION_MS // 1000}s – {MAX_DURATION_MS // 1000}s",
            "per_artist_cap": PER_ARTIST_CAP,
            "exclude": ["无 artist-credit", "标题为空", "video=true", "同一 MBID 或同(标题,主艺人)重复项"],
            "dedupe_keys": ["id", "(normalized title, primary artist)"],
        },
        "sources": [
            {
                "name": "MusicBrainz",
                "endpoint": API,
                "license": "CC0-1.0",
                "policy": "1 req/s, 自定义 User-Agent",
                "docs": "https://musicbrainz.org/doc/MusicBrainz_API",
            }
        ],
        "notice": "仅元数据，不含音频文件；音频不随本数据集分发。",
        "per_artist": per_artist,
        "request_log": log,
        "songs": songs,
    }
    return dataset


def write_outputs(dataset: dict, out_dir: Path) -> None:
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "songs.json").write_text(
        json.dumps(dataset, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )

    columns = [
        "id", "title", "artist", "artist_credit", "artist_name_zh", "artist_region",
        "duration_sec", "first_release_date", "release_title", "release_mbid",
        "disambiguation", "isrc", "source", "source_url", "release_url",
        "source_query", "source_score", "fetched_at", "license",
    ]
    with (out_dir / "songs.csv").open("w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=columns, extrasaction="ignore")
        writer.writeheader()
        writer.writerows(dataset["songs"])


def check(out_dir: Path) -> int:
    path = out_dir / "songs.json"
    if not path.exists():
        print(f"缺少 {path}", file=sys.stderr)
        return 1

    dataset = json.loads(path.read_text(encoding="utf-8"))
    songs = dataset.get("songs", [])
    problems: list[str] = []

    ids = [s["id"] for s in songs]
    if len(ids) != len(set(ids)):
        problems.append("存在重复 id")

    for song in songs:
        for field in ("id", "title", "artist", "source_url", "license", "fetched_at"):
            if not song.get(field):
                problems.append(f"{song.get('id', '?')} 缺少 {field}")
        if song["duration_sec"] is not None and not (60 <= song["duration_sec"] <= 600):
            problems.append(f"{song['id']} 时长越界: {song['duration_sec']}")
        if not song["source_url"].startswith("https://musicbrainz.org/recording/"):
            problems.append(f"{song['id']} 来源链接异常")

    if not songs:
        print("数据集为空：抓取全部失败或被跳过", file=sys.stderr)
        return 1

    print(f"记录数: {len(songs)}")
    print(f"艺人覆盖: {len({s['artist_name_zh'] for s in songs})}")
    print(f"年份范围: {min((s['first_release_date'][:4] for s in songs if s['first_release_date']), default='?')}"
          f" – {max((s['first_release_date'][:4] for s in songs if s['first_release_date']), default='?')}")
    if problems:
        print(f"发现 {len(problems)} 个问题：")
        for problem in problems[:20]:
            print("  -", problem)
        return 1

    print("校验通过：字段完整、ID 唯一、时长与来源链接合法")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default="data/cpop")
    parser.add_argument("--target", type=int, default=120)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()

    out_dir = Path(args.out)
    if args.check:
        return check(out_dir)

    dataset = collect(args.target, out_dir)
    write_outputs(dataset, out_dir)
    print(f"\n已写入 {out_dir}/songs.json 与 songs.csv，共 {len(dataset['songs'])} 首")
    return check(out_dir)


if __name__ == "__main__":
    raise SystemExit(main())
