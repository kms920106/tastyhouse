import json
import re
import sys

TARGET_COMMAND = re.compile(r"^/(task-[\w-]+|plan|oh-my-claudecode:(plan|omc-plan|ralplan))$")
COMMAND_NAME = re.compile(r"<command-name>([^<]+)</command-name>")
HEADING = "다른 탭에서 실행할 명령"
NO_NEXT = re.compile(r"^\s*다음 명령 없음\s*:", re.M)
CODE_BLOCK = re.compile(r"```[^\n]*\n(.*?)```", re.S)
COMMAND_LINE = re.compile(r"^\s*/\S", re.M)


def user_text(row):
    content = row.get("message", {}).get("content")
    if isinstance(content, str):
        return content
    if not isinstance(content, list):
        return ""
    if any(isinstance(b, dict) and b.get("type") == "tool_result" for b in content):
        return ""
    return "\n".join(b.get("text", "") for b in content if isinstance(b, dict) and b.get("type") == "text")


def assistant_text(row):
    blocks = row.get("message", {}).get("content") or []
    if not isinstance(blocks, list):
        return None
    texts = [b.get("text", "") for b in blocks if isinstance(b, dict) and b.get("type") == "text"]
    return "\n".join(texts) if texts else None


try:
    payload = json.load(sys.stdin)
except Exception:
    sys.exit(0)

if payload.get("stop_hook_active"):
    sys.exit(0)

path = payload.get("transcript_path")
if not path:
    sys.exit(0)

last_command = None
last_text = None
try:
    with open(path, encoding="utf-8") as f:
        for line in f:
            try:
                row = json.loads(line)
            except Exception:
                continue
            if row.get("isSidechain"):
                continue
            kind = row.get("type")
            if kind == "user" and not row.get("isMeta"):
                names = COMMAND_NAME.findall(user_text(row))
                if names:
                    last_command = names[-1].strip()
            elif kind == "assistant":
                text = assistant_text(row)
                if text is not None:
                    last_text = text
except Exception:
    sys.exit(0)

if not last_command or not TARGET_COMMAND.match(last_command):
    sys.exit(0)

text = payload.get("last_assistant_message")
if text is None:
    text = last_text or ""

if not text.strip():
    sys.exit(0)

if NO_NEXT.search(text):
    sys.exit(0)

heading_at = text.rfind(HEADING)
if heading_at >= 0 and any(COMMAND_LINE.search(block) for block in CODE_BLOCK.findall(text[heading_at:])):
    sys.exit(0)

print(json.dumps({
    "decision": "block",
    "reason": (
        f"{last_command} 세션의 응답 맨 끝에 다음 명령이 없습니다. "
        "응답 맨 끝에 '**다른 탭에서 실행할 명령**' 줄과, 그 아래 다음 명령을 한 줄에 하나씩 담은 코드 블록을 덧붙이세요. "
        "결과별 명령은 docs/workflow/README.md의 '세션 종료 시 다음 명령' 절의 표를 따릅니다. "
        "다음 명령이 없는 상황(질문 대기·실패로 중단·지적 없음 등)이면 코드 블록 대신 '다음 명령 없음: {사유}' 한 줄을 적으세요. "
        "작업이 아직 진행 중(백그라운드 빌드·테스트·에이전트 결과 대기 등)이면 '다른 탭에서 실행할 명령' 제목을 붙이지 말고 '다음 명령 없음: 진행 중({기다리는 것})' 한 줄만 적으세요. 제목은 작업이 끝난 최종 보고에만 붙입니다. "
        "앞서 쓴 보고를 반복하지 말고 이 부분만 덧붙입니다."
    ),
}, ensure_ascii=False))
