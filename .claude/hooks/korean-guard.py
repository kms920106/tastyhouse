import json
import re
import sys

MIN_LENGTH = 200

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
stripped = re.sub(r"`[^`]*`", "", stripped)

if len(stripped.strip()) < MIN_LENGTH:
    sys.exit(0)

if re.search(r"[가-힣]", stripped):
    sys.exit(0)

print(json.dumps({
    "decision": "block",
    "reason": "직전 응답에 한글이 전혀 없습니다. 프로젝트 규칙(루트 CLAUDE.md '모든 응답은 한국어')에 따라 같은 내용을 한국어로 다시 작성해 답변하세요. 코드 식별자·명령어·경로·고유명사만 영어로 둡니다."
}, ensure_ascii=False))
