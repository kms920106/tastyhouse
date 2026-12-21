"""git 훅 우회를 막는 PreToolUse(Bash) 훅.

`.githooks/pre-commit`은 결제·인가 경로 변경의 통합 테스트 통과 기록을 검사하는
유일한 커밋 전 관문이다. AI 세션이 다음 방법으로 이 관문을 건너뛰지 못하게 한다.

- git commit/push/merge/rebase/am/cherry-pick/revert 의 --no-verify
- git commit 의 짧은 옵션 -n (묶음 -an 등 포함)
- git -c core.hooksPath=... 로 훅 경로를 바꿔 실행
- git config 로 core.hooksPath 를 .githooks 가 아닌 값으로 바꾸거나 해제

`bash -c "..."` 같은 중첩 셸 문자열은 해석하지 않는다. 경위는 docs/workflow/README.md 결정 0103.
"""

import json
import re
import shlex
import sys

VERIFY_SUBCOMMANDS = {"commit", "push", "merge", "rebase", "am", "cherry-pick", "revert"}
COMMIT_VALUE_SHORT_OPTS = set("mFCctS")
GIT_GLOBAL_VALUE_OPTS = {"-C", "-c", "--git-dir", "--work-tree", "--namespace", "--exec-path"}
SEPARATORS = {";", "&&", "||", "|", "&", "(", ")", "|&", ";;"}
EXPECTED_HOOKS_PATH = ".githooks"


def block(reason: str) -> None:
    print(
        f"git 훅 우회가 금지돼 있습니다: {reason}\n"
        "pre-commit 훅이 막았다면 리포 루트에서 `python3 backend/scripts/integration_guard.py run`을 "
        "통과시킨 뒤 다시 커밋하세요(루트 CLAUDE.md의 \"GIT 규칙\").",
        file=sys.stderr,
    )
    sys.exit(2)


HEREDOC_START = re.compile(r"<<-?\s*(['\"]?)([A-Za-z_][A-Za-z0-9_]*)\1")


def strip_heredoc_bodies(command: str) -> str:
    lines = command.split("\n")
    kept = []
    pending = []
    for line in lines:
        if pending:
            if line.strip() == pending[0]:
                pending.pop(0)
            continue
        kept.append(HEREDOC_START.sub(" ", line))
        pending.extend(match.group(2) for match in HEREDOC_START.finditer(line))
    return "\n".join(kept)


def tokenize(command: str):
    lexer = shlex.shlex(strip_heredoc_bodies(command), posix=True, punctuation_chars=";&|()")
    lexer.whitespace_split = True
    return list(lexer)


def segments(tokens):
    current = []
    for token in tokens:
        if token in SEPARATORS:
            if current:
                yield current
            current = []
        else:
            current.append(token)
    if current:
        yield current


def is_git(token: str) -> bool:
    return token == "git" or token.endswith("/git")


def is_hooks_path_key(text: str) -> bool:
    return text.lower().startswith("core.hookspath")


def check_commit_short_options(args) -> None:
    skip_next = False
    for arg in args:
        if skip_next:
            skip_next = False
            continue
        if arg == "--":
            return
        if arg.startswith("--") or not arg.startswith("-") or arg == "-":
            continue
        for index, char in enumerate(arg[1:]):
            if char == "n":
                block(f"git commit {arg}")
            if char in COMMIT_VALUE_SHORT_OPTS:
                if index == len(arg) - 2:
                    skip_next = True
                break


def check_config(args) -> None:
    lowered = [arg.lower() for arg in args]
    for position, arg in enumerate(args):
        if not is_hooks_path_key(arg):
            continue
        if "--unset" in lowered or "--unset-all" in lowered or "--remove-section" in lowered:
            block("core.hooksPath 해제")
        if "=" in arg:
            value = arg.split("=", 1)[1]
        elif position + 1 < len(args):
            value = args[position + 1]
        else:
            return
        if value != EXPECTED_HOOKS_PATH:
            block(f"core.hooksPath를 {value!r}로 변경")


def check_git(args) -> None:
    position = 0
    while position < len(args):
        arg = args[position]
        if arg in GIT_GLOBAL_VALUE_OPTS:
            value = args[position + 1] if position + 1 < len(args) else ""
            if arg == "-c" and is_hooks_path_key(value):
                block(f"git -c {value}")
            position += 2
            continue
        if arg.startswith("-c") and is_hooks_path_key(arg[2:]):
            block(f"git {arg}")
        if arg.startswith("--config-env") or arg.startswith("-"):
            if arg.startswith("--config-env") and "hookspath" in arg.lower():
                block(f"git {arg}")
            position += 1
            continue
        break
    if position >= len(args):
        return
    subcommand, rest = args[position], args[position + 1:]
    if subcommand in VERIFY_SUBCOMMANDS and "--no-verify" in rest[: rest.index("--") if "--" in rest else len(rest)]:
        block(f"git {subcommand} --no-verify")
    if subcommand == "commit":
        check_commit_short_options(rest)
    if subcommand == "config":
        check_config(rest)


def main() -> None:
    try:
        payload = json.load(sys.stdin)
    except json.JSONDecodeError:
        sys.exit(0)
    command = (payload.get("tool_input") or {}).get("command") or ""
    if "git" not in command:
        sys.exit(0)
    try:
        tokens = tokenize(command)
    except ValueError:
        stripped = strip_heredoc_bodies(command)
        if re.search(r"\bgit\b.*--no-verify", stripped) or re.search(r"(?i)core\.hookspath", stripped):
            block("해석할 수 없는 명령에 훅 우회 의심 표기가 있음")
        sys.exit(0)
    for segment in segments(tokens):
        for position, token in enumerate(segment):
            if is_git(token):
                check_git(segment[position + 1:])
                break
    sys.exit(0)


if __name__ == "__main__":
    main()
