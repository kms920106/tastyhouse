import json
import re
import sys

MIN_LENGTH = 200
MIN_HANGUL_RATIO = 0.2

try:
    payload = json.load(sys.stdin)
except Exception:
    sys.exit(0)

if payload.get("stop_hook_active"):
    sys.exit(0)

text = payload.get("last_assistant_message") or ""

if not text:
    path = payload.get("transcript_path")
    if path:
        try:
            with open(path, encoding="utf-8") as f:
                for line in f:
                    try:
                        row = json.loads(line)
                    except Exception:
                        continue
                    if row.get("type") != "assistant" or row.get("isSidechain"):
                        continue
                    blocks = row.get("message", {}).get("content") or []
                    parts = [b.get("text", "") for b in blocks if isinstance(b, dict) and b.get("type") == "text"]
                    if parts:
                        text = "\n".join(parts)
        except Exception:
            sys.exit(0)

stripped = re.sub(r"```.*?```", "", text, flags=re.S)
stripped = re.sub(r"^(?: {4}|\t).*$", "", stripped, flags=re.M)
stripped = re.sub(r"`[^`]*`", "", stripped)
stripped = re.sub(r"\]\([^)]*\)", "]", stripped)
stripped = re.sub(r"https?://\S+", "", stripped)

if len(stripped.strip()) < MIN_LENGTH:
    sys.exit(0)

hangul = len(re.findall(r"[가-힣]", stripped))
latin = len(re.findall(r"[A-Za-z]", stripped))

if hangul + latin == 0 or hangul / (hangul + latin) >= MIN_HANGUL_RATIO:
    sys.exit(0)

print(json.dumps({
    "decision": "block",
    "reason": f"직전 응답의 본문이 대부분 영어입니다(코드·경로 제외 한글 비율 {hangul / (hangul + latin):.2f}, 기준 {MIN_HANGUL_RATIO}). 한글 머리글 한 줄만 있는 영어 응답도 여기에 해당합니다. 프로젝트 규칙(루트 CLAUDE.md '모든 응답은 한국어')에 따라 같은 내용을 한국어로 다시 작성해 답변하세요. 코드 식별자·명령어·경로·고유명사만 영어로 둡니다."
}, ensure_ascii=False))
