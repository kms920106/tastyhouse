#!/usr/bin/env python3
"""결제·인가 경로 변경의 통합 테스트 실행을 판정·실행·기록·검사한다.

판정 규칙의 단일 소유처다. 설계 근거는 backend/AGENTS.md 결정 0091.

  affected [--staged]  대상 경로와 Gradle 태스크 출력
  run                  대상 통합 테스트 실행 후 스탬프 기록 (0 성공/대상 없음, 1 실패, 2 Docker 미기동, 3 도중 변경)
  check                스테이징된 대상 파일이 모두 스탬프에 있는지 검사 (0 통과, 1 거절)
"""
import os
import re
import subprocess
import sys
from pathlib import Path

WEB = ":web-api:integrationTest"
ADMIN = ":admin-api:integrationTest"
CEO = ":ceo-api:integrationTest"
BATCH = ":batch-module:integrationTest"
JPA = ":infrastructure:jpa:integrationTest"
CROSS = ":cross-app-integration-test:integrationTest"
ALL_APPS = frozenset({WEB, ADMIN, CEO})
TASK_ORDER = [JPA, WEB, ADMIN, CEO, BATCH, CROSS]

DELETED = "DELETED"
STAMP_FILE = "integration-stamps"

PACKAGE_KEYWORD = re.compile(
    r"/com/tastyhouse/(.+/)?(order|payment|coupon|point|reservation|auth|pg|tosspayments"
    r"|security|emailverification|phoneverification|product)/"
)
MONEY_INPUT_FILE = re.compile(
    r"/[^/]*(DeliveryTip|DeliveryArea|ShopOrderContext|GeoDistance"
    r"|PublicHolidayCalendar|PointInPolygon|MemberDeliveryAddress|ShopOrderAvailability|ScheduledOrderSlot)[^/]*\.java$"
)
OWNERSHIP_TOKEN = re.compile(r"ACCESS_DENIED|OwnershipValidator")
CROSS_APP_KEYWORD = re.compile(r"/(payment|pg|tosspayments|coupon|point|order)/")
CROSS_APP_TRIGGER_TASKS = frozenset({WEB, ADMIN})
INTEGRATION_TEST_DIR = re.compile(r"(^|/)src/test/java/(.+/)?integration/")

WHOLE_MODULE_PREFIXES = (
    "backend/security-core/",
    "backend/security-module/",
    "backend/infrastructure/tosspayments/",
    "backend/cross-app-integration-test/",
)
PREREQUISITE_PATHS = frozenset({
    "backend/schema.sql",
    "backend/web-api/build.gradle",
    "backend/admin-api/build.gradle",
    "backend/ceo-api/build.gradle",
    "backend/batch-module/build.gradle",
    "backend/infrastructure/jpa/build.gradle",
    "backend/cross-app-integration-test/build.gradle",
})

TASK_MAPPING = (
    (("backend/cross-app-integration-test/",), frozenset({CROSS})),
    (("backend/web-api/", "backend/web-application/"), frozenset({WEB})),
    (("backend/admin-api/", "backend/admin-application/"), frozenset({ADMIN})),
    (("backend/ceo-api/", "backend/ceo-application/"), frozenset({CEO})),
    (("backend/batch-module/", "backend/batch-application/"), frozenset({BATCH})),
    (("backend/infrastructure/tosspayments/", "backend/infrastructure/pg/"), frozenset({WEB, ADMIN, BATCH})),
    (("backend/infrastructure/jpa/",), ALL_APPS | {JPA, BATCH}),
    (
        ("backend/security-core/", "backend/security-module/", "backend/api-common-module/"),
        ALL_APPS,
    ),
    (
        ("backend/domain/", "backend/application-core/", "backend/infrastructure/"),
        ALL_APPS | {BATCH},
    ),
)


def matches_keyword(path, before, after):
    if PACKAGE_KEYWORD.search(path):
        return True
    if MONEY_INPUT_FILE.search(path):
        return True
    if path.endswith(".java") and any(
        content is not None and OWNERSHIP_TOKEN.search(content) for content in (before, after)
    ):
        return True
    if path.startswith(WHOLE_MODULE_PREFIXES):
        return True
    if INTEGRATION_TEST_DIR.search(path):
        return True
    if path.endswith("src/test/resources/application-integration.yml"):
        return True
    if path.startswith("backend/infrastructure/jpa/") and path.endswith("IntegrationTest.java"):
        return True
    return path in PREREQUISITE_PATHS


def mapped_tasks(path):
    if path == "backend/schema.sql":
        return ALL_APPS | {BATCH, CROSS}
    for prefixes, tasks in TASK_MAPPING:
        if path.startswith(prefixes):
            return with_cross_app(path, tasks)
    return frozenset()


def with_cross_app(path, tasks):
    if tasks & CROSS_APP_TRIGGER_TASKS and CROSS_APP_KEYWORD.search(path):
        return tasks | {CROSS}
    return tasks


def tasks_for(path, before, after):
    if path.endswith(".md"):
        return frozenset()
    tasks = mapped_tasks(path)
    if not tasks or not matches_keyword(path, before, after):
        return frozenset()
    return tasks


def ordered(tasks):
    return [task for task in TASK_ORDER if task in tasks]


def git(root, *args, check=True):
    result = subprocess.run(
        ["git", "-c", "core.quotePath=false", *args], cwd=root, capture_output=True, text=True, errors="replace"
    )
    if check and result.returncode != 0:
        raise RuntimeError(f"git {' '.join(args)} 실패: {result.stderr.strip()}")
    return result


def lines(output):
    return [line for line in output.splitlines() if line]


def changed_paths(root, staged):
    if staged:
        return sorted(set(lines(git(root, "diff", "--cached", "--name-only", "--no-renames").stdout)))
    tracked = lines(git(root, "diff", "--name-only", "--no-renames", "HEAD").stdout)
    untracked = lines(git(root, "ls-files", "--others", "--exclude-standard").stdout)
    return sorted(set(tracked) | set(untracked))


def head_content(root, path):
    result = git(root, "show", f"HEAD:{path}", check=False)
    return result.stdout if result.returncode == 0 else None


def after_content(root, path, staged):
    if staged:
        result = git(root, "show", f":{path}", check=False)
        return result.stdout if result.returncode == 0 else None
    file = Path(root) / path
    if not file.is_file():
        return None
    return file.read_text(encoding="utf-8", errors="replace")


def affected(root, staged):
    targets = {}
    for path in changed_paths(root, staged):
        if path.endswith(".md"):
            continue
        if not mapped_tasks(path):
            continue
        tasks = tasks_for(path, head_content(root, path), after_content(root, path, staged))
        if tasks:
            targets[path] = tasks
    return targets


def stamp_path(root):
    common = git(root, "rev-parse", "--git-common-dir").stdout.strip()
    return (Path(root) / common).resolve() / STAMP_FILE


def read_stamps(root):
    file = stamp_path(root)
    if not file.is_file():
        return set()
    stamps = set()
    for line in file.read_text(encoding="utf-8").splitlines():
        blob, sep, path = line.partition("\t")
        if sep:
            stamps.add((blob, path))
    return stamps


def append_stamps(root, snapshot):
    with stamp_path(root).open("a", encoding="utf-8") as out:
        for path in sorted(snapshot):
            out.write(f"{snapshot[path]}\t{path}\n")


def worktree_blob(root, path):
    if not (Path(root) / path).is_file():
        return DELETED
    return git(root, "hash-object", "--", path).stdout.strip()


def staged_blob(root, path):
    result = git(root, "rev-parse", "--verify", "--quiet", f":{path}", check=False)
    return result.stdout.strip() if result.returncode == 0 else DELETED


def snapshot_of(root, paths):
    return {path: worktree_blob(root, path) for path in paths}


def docker_env(environ=None):
    env = dict(os.environ if environ is None else environ)
    socket = Path.home() / ".docker" / "run" / "docker.sock"
    if not env.get("DOCKER_HOST") and socket.exists():
        env["DOCKER_HOST"] = f"unix://{socket}"
        env["TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE"] = "/var/run/docker.sock"
    return env


def docker_available(env):
    try:
        result = subprocess.run(["docker", "info"], env=env, capture_output=True, timeout=30)
    except (FileNotFoundError, subprocess.TimeoutExpired):
        return False
    return result.returncode == 0


def run_gradle(root, tasks, env):
    return subprocess.run(["./gradlew", *tasks], cwd=Path(root) / "backend", env=env).returncode


def print_targets(targets):
    for path in sorted(targets):
        print(f"  {path}")
    print("실행 태스크: " + " ".join(ordered(set().union(*targets.values()))))


def command_affected(root, staged):
    targets = affected(root, staged)
    if not targets:
        print("통합 테스트 대상 없음")
        return 0
    print("통합 테스트 대상 경로:")
    print_targets(targets)
    return 0


def command_run(root, gradle=run_gradle, docker_check=docker_available, environ=None):
    targets = affected(root, staged=False)
    if not targets:
        print("통합 테스트 대상 없음")
        return 0
    print("통합 테스트 대상 경로:")
    print_targets(targets)
    env = docker_env(environ)
    if not docker_check(env):
        print("Docker 미기동: Docker를 기동한 뒤 다시 실행하세요. 통합 테스트를 실행하지 않았습니다.", file=sys.stderr)
        return 2
    snapshot = snapshot_of(root, targets)
    tasks = ordered(set().union(*targets.values()))
    if gradle(root, tasks, env) != 0:
        print("통합 테스트 실패: 스탬프를 기록하지 않았습니다.", file=sys.stderr)
        return 1
    if snapshot_of(root, targets) != snapshot:
        print("테스트 도중 다른 세션이 대상 파일을 바꿈: 스탬프를 기록하지 않았습니다. run을 다시 실행하세요.", file=sys.stderr)
        return 3
    append_stamps(root, snapshot)
    print(f"통합 테스트 통과: 스탬프 {len(snapshot)}건 기록")
    return 0


def command_check(root):
    targets = affected(root, staged=True)
    if not targets:
        return 0
    stamps = read_stamps(root)
    missing = sorted(path for path in targets if (staged_blob(root, path), path) not in stamps)
    if not missing:
        return 0
    print("커밋 거절: 아래 결제·인가 경로 파일이 이 내용으로 통합 테스트를 통과한 기록이 없습니다.", file=sys.stderr)
    for path in missing:
        print(f"  {path}", file=sys.stderr)
    print("리포 루트에서 python3 backend/scripts/integration_guard.py run 을 실행한 뒤 다시 커밋하세요.", file=sys.stderr)
    return 1


def repo_root():
    result = subprocess.run(
        ["git", "rev-parse", "--show-toplevel"], capture_output=True, text=True
    )
    if result.returncode != 0:
        print("git 저장소 안에서 실행하세요.", file=sys.stderr)
        sys.exit(1)
    return result.stdout.strip()


def main(argv):
    usage = "사용법: integration_guard.py {affected [--staged] | run | check}"
    if not argv:
        print(usage, file=sys.stderr)
        return 64
    root = repo_root()
    command, options = argv[0], argv[1:]
    if command == "affected" and options in ([], ["--staged"]):
        return command_affected(root, staged=bool(options))
    if command == "run" and not options:
        return command_run(root)
    if command == "check" and not options:
        return command_check(root)
    print(usage, file=sys.stderr)
    return 64


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
