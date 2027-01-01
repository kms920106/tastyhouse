#!/usr/bin/env python3
"""프로젝트 리뷰 문서(docs/review/{날짜}/*.md)의 형식을 검사한다.

사용법
  check_format.py {문서 또는 날짜 폴더} ...   형식 검사(오류가 있으면 종료 코드 1)
  check_format.py --find-prev {영역 문서}     비교 대상 문서의 경로 출력

형식만 본다. 등급의 타당성, 근거의 진위, 의미가 같은 중복 지적은 판단하지 않는다.
"""
import re
import sys
from pathlib import Path

AREAS = {"backend": "BE", "frontend": "FE", "security": "SEC", "ops": "OPS"}
GRADES = ["CRITICAL", "HIGH", "MEDIUM", "LOW"]
AREA_HEADER = ["작성일", "기준 커밋", "미커밋 변경", "범위", "하지 않은 것", "비교 대상", "요약"]
README_HEADER = ["작성일", "기준 커밋", "미커밋 변경", "요약"]
AREA_SECTIONS = ["지적 목록", "이전 지적 처리", "문제없던 영역", "확인하지 못한 것"]
README_SECTIONS = ["영역별 문서", "우선순위", "이전 지적 요약", "이번에 보지 않은 영역"]
FIELDS = ["확신도", "이전 리뷰", "근거", "영향", "개선 방향", "작업 크기"]
CONFIDENCES = ["재확인", "확인", "추정"]
SIZES = ["작음", "중간", "큼"]
STATUSES = ["해결", "잔존", "미확인"]
PROGRESS_FILE = "STATUS.md"
PROGRESS_HEADER = ["순서", "ID", "제목", "상태", "근거·메모"]
PROGRESS = ["대기", "진행 중", "플랜 진행", "검증 대기", "완료", "보류", "안 함"]
PROGRESS_WITHOUT_MEMO = ["대기", "진행 중"]

NUMBER = r"(?:BE|FE|SEC|OPS)-\d{2,}"
FINDING_HEADING = re.compile(r"^#{2,4}\s+\[?([A-Z]{1,3}-?\d+)\]?[.\s]")
OLD_FINDING = re.compile(r"^(?:#{2,4}\s+|(?:- )?\*\*)\[?([A-Z]{1,3}-?\d+)\]?[.\s]")
STRICT_FINDING = re.compile(r"^### (" + NUMBER + r")\. \[(" + "|".join(GRADES) + r")\] \S")
ANY_GRADE = re.compile(r"\[(" + "|".join(GRADES) + r")\]")
LABEL = re.compile(r"\d{4}-\d{2}-\d{2}(?:\(\d{4}\))? [A-Z]{1,3}-?\d+(?!\d)")
SUMMARY = re.compile(r"^CRITICAL (\d+) · HIGH (\d+) · MEDIUM (\d+) · LOW (\d+) \(총 (\d+)건\)$")
FIELD_LINE = re.compile(r"^- \*\*([^*]+)\*\*:(.*)$")
OLD_TABLE_FINDING = re.compile(r"^\| ([A-Z]{1,3}-?\d+) \|")
EXTRA_ID = re.compile(r"^X\d+$")
DATE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
PREV_DIR = re.compile(r"^_prev-(\d{4})$")


class Doc:
    def __init__(self, path):
        self.path = Path(path)
        self.lines = without_code_blocks(self.path.read_text(encoding="utf-8"))
        self.title = next((line for line in self.lines if line.startswith("# ")), None)
        self.sections = {}
        self.section_order = []
        self.preamble = []
        body = self.preamble
        for line in self.lines:
            if line.startswith("## "):
                name = line[3:].strip()
                self.section_order.append(name)
                body = self.sections.setdefault(name, [])
            else:
                body.append(line)
        self.header = fields_of(self.preamble)
        self.findings = self._findings()

    def _findings(self):
        pattern = OLD_FINDING if self.is_old_format else FINDING_HEADING
        lines = self.lines if self.is_old_format else self.sections["지적 목록"]
        findings, current = [], None
        for line in lines:
            match = pattern.match(line)
            if match:
                current = {"id": match.group(1), "heading": line, "body": []}
                findings.append(current)
            elif re.match(r"^#{1,3} ", line):
                current = None
            elif current is not None:
                current["body"].append(line)
        return findings

    @property
    def is_damaged(self):
        return self.title is None or not (self.findings or self.says_no_finding)

    @property
    def says_no_finding(self):
        return any(line.strip() == "지적 없음" for line in self.sections.get("지적 목록", []))

    @property
    def is_old_format(self):
        return any(name not in self.sections for name in AREA_SECTIONS)

    def previous_rows(self):
        return [row for row in table_rows(self.sections.get("이전 지적 처리", [])) if row[0] != "이전 번호"]


def without_code_blocks(text):
    lines, inside = [], False
    for line in text.splitlines():
        if line.lstrip().startswith("```"):
            inside = not inside
            lines.append("  (코드)")
        elif not inside:
            lines.append(line)
    return lines


def fields_of(lines):
    fields, name = [], None
    for line in lines:
        match = FIELD_LINE.match(line)
        if match:
            name = match.group(1).strip()
            fields.append([name, match.group(2).strip()])
        elif name and line.startswith("  ") and line.strip():
            fields[-1][1] = (fields[-1][1] + " " + line.strip()).strip()
        elif line.strip():
            name = None
    return fields


def table_rows(lines):
    rows = []
    for line in lines:
        if line.startswith("|") and not re.match(r"^\|[\s:|-]+\|$", line):
            rows.append([cell.strip() for cell in re.split(r"(?<!\\)\|", line.strip().strip("|"))])
    return rows


def review_dir(path):
    parent = path.resolve().parent
    return parent.parent if PREV_DIR.match(parent.name) else parent


def label_prefix(path):
    parent = path.resolve().parent
    prev = PREV_DIR.match(parent.name)
    return f"{parent.parent.name}({prev.group(1)})" if prev else parent.name


def find_previous(path):
    path = Path(path)
    today = review_dir(path)
    if not today.parent.is_dir():
        return None
    copies = sorted(today.glob("_prev-*"), reverse=True) if today.is_dir() else []
    dates = sorted((d for d in today.parent.iterdir() if DATE.match(d.name) and d.name < today.name), reverse=True)
    for folder in copies + dates:
        candidate = folder / path.name
        if candidate.is_file() and not Doc(candidate).is_damaged:
            return candidate
    return None


def check_header(doc, expected, errors):
    names = [name for name, _ in doc.header]
    if names != expected:
        errors.append(f"머리말 항목은 {expected} 순서여야 합니다. 현재: {names}")
    values = dict(doc.header)
    errors.extend(f"머리말 '{name}'이 비어 있습니다" for name, value in doc.header if not value)
    folder = review_dir(doc.path).name
    if DATE.match(folder) and values.get("작성일") and values["작성일"] != folder:
        errors.append(f"작성일 {values['작성일']}이 폴더 날짜 {folder}와 다릅니다")
    return values


def check_sections(doc, expected, errors):
    if doc.section_order != expected:
        errors.append(f"절은 {expected} 순서여야 합니다. 현재: {doc.section_order}")
    for name in expected:
        if name in doc.sections and not any(line.strip() for line in doc.sections[name]):
            errors.append(f"'{name}' 절이 비어 있습니다. 내용이 없으면 '없음'으로 적습니다")


def parse_summary(values, errors):
    match = SUMMARY.match(values.get("요약", ""))
    if not match:
        errors.append("요약은 'CRITICAL n · HIGH n · MEDIUM n · LOW n (총 n건)' 형식이어야 합니다")
        return None
    return [int(value) for value in match.groups()]


def check_finding(finding, prefix, errors):
    number, heading = finding["id"], finding["heading"]
    if not ANY_GRADE.search(heading):
        errors.append(f"{number}: 등급이 없습니다")
    if not STRICT_FINDING.match(heading) or not number.startswith(prefix + "-"):
        errors.append(f"{number}: 제목은 '### {prefix}-01. [등급] 문제' 형식이어야 합니다")
    fields = fields_of(finding["body"])
    names = [name for name, _ in fields]
    if names != FIELDS:
        errors.append(f"{number}: 항목은 {FIELDS} 순서여야 합니다. 현재: {names}")
    errors.extend(f"{number}: '{name}'이 비어 있습니다" for name, value in fields if not value)
    values = dict(fields)
    for name, allowed in (("확신도", CONFIDENCES), ("작업 크기", SIZES)):
        value = values.get(name)
        if value and re.split(r"[\s(,.]", value)[0] not in allowed:
            errors.append(f"{number}: '{name}'은 {allowed} 중 하나로 시작해야 합니다")
    previous = values.get("이전 리뷰")
    if previous and not previous.startswith("신규") and not LABEL.search(previous):
        errors.append(f"{number}: '이전 리뷰'는 '신규' 또는 '2027-01-01 BE-07' 형식이어야 합니다")
    return values


def check_previous(doc, values, findings, errors, warnings):
    expected = find_previous(doc.path)
    stated = values.get("비교 대상", "").strip("`")
    if expected is None:
        if stated != "없음":
            errors.append("비교할 이전 문서가 없으므로 비교 대상은 '없음'이어야 합니다")
    elif "/" not in stated or not expected.resolve().as_posix().endswith("/" + stated.lstrip("./")):
        errors.append(f"비교 대상은 가장 최근 문서인 {display_path(expected)}여야 합니다(경로만 적습니다)")
    if expected and Doc(expected).is_old_format:
        warnings.append(f"비교 대상이 옛 형식입니다. {expected.name}의 지적이 표에 모두 있는지 직접 대조하세요")

    rows = doc.previous_rows()
    labels = [row[0] for row in rows]
    required = previous_labels(expected) if expected else set()
    errors.extend(f"이전 지적 처리 표에 '{label}'이 없습니다" for label in sorted(required - set(labels)))
    errors.extend(f"이전 지적 처리 표에 '{label}'이 중복됩니다" for label in sorted({x for x in labels if labels.count(x) > 1}))

    linked = {}
    siblings = all_findings(doc.path)
    for row in rows:
        if len(row) != 3 or not LABEL.fullmatch(row[0]) or row[1] not in STATUSES or not row[2]:
            errors.append(f"이전 지적 처리 표의 행이 형식에 맞지 않습니다: {row}")
            continue
        linked[row[0]] = current_numbers(row)
        for number in linked[row[0]]:
            if number not in siblings:
                errors.append(f"이전 지적 처리 표가 없는 지적 {number}을 가리킵니다")
            elif row[0] not in previous_labels_of(siblings[number]):
                errors.append(f"{number}: 표에는 '{row[0]}'과 연결됐지만 '이전 리뷰'에 그 번호가 없습니다")

    known, complete = known_labels(doc.path)
    for number, fields in findings.items():
        for label in LABEL.findall(fields.get("이전 리뷰", "")):
            if label in linked:
                if number not in linked[label]:
                    errors.append(f"{number}: '이전 리뷰'가 '{label}'인데 표의 그 행이 {number}을 가리키지 않습니다")
            elif complete and label not in known:
                errors.append(f"{number}: '이전 리뷰'의 '{label}'은 이전 문서에 없는 지적입니다")


def current_numbers(row):
    if row[1] == "해결":
        return []
    match = re.match(NUMBER + r"(?:\s*,\s*" + NUMBER + r")*", re.sub(r"[*`\[\]]", "", row[2]))
    return re.findall(NUMBER, match.group(0)) if match else []


def previous_labels(path):
    previous = Doc(path)
    labels = {f"{label_prefix(path)} {finding['id']}" for finding in previous.findings}
    return labels | {
        row[0] for row in previous.previous_rows()
        if len(row) >= 3 and row[1] != "해결" and not current_numbers(row)
    }


def previous_labels_of(finding):
    return LABEL.findall(dict(fields_of(finding["body"])).get("이전 리뷰", ""))


def known_labels(path):
    """모든 영역의 비교 대상에 있는 지적 번호와, 그 목록이 완전한지(옛 형식이 없는지)를 돌려준다."""
    labels, complete = set(), True
    for area in AREAS:
        previous = find_previous(path.parent / f"{area}.md")
        if previous:
            labels |= previous_labels(previous)
            complete = complete and not Doc(previous).is_old_format
    previous = find_previous_progress(path)
    if previous:
        labels |= {label for label in carried_ids(previous) if LABEL.fullmatch(label)}
    return labels, complete


def display_path(path):
    return "docs/review/" + "/".join(relative_parts(path))


def relative_parts(path):
    parts = path.resolve().parts
    return parts[-3:] if PREV_DIR.match(path.resolve().parent.name) else parts[-2:]


def area_docs(folder):
    return {area: Doc(folder / f"{area}.md") for area in AREAS if (folder / f"{area}.md").is_file()}


def all_findings(path):
    return {finding["id"]: finding for doc in area_docs(path.parent).values() for finding in doc.findings}


def check_area(doc, errors, warnings):
    area = doc.path.stem
    prefix = AREAS[area]
    if not re.match(rf"^# {area} 프로젝트 리뷰 \(\d{{4}}-\d{{2}}-\d{{2}}\)$", doc.title or ""):
        errors.append(f"제목은 '# {area} 프로젝트 리뷰 (YYYY-MM-DD)' 형식이어야 합니다")
    values = check_header(doc, AREA_HEADER, errors)
    check_sections(doc, AREA_SECTIONS, errors)

    findings, counts, order = {}, [0] * len(GRADES), []
    for finding in doc.findings:
        if finding["id"] in findings:
            errors.append(f"{finding['id']}: 번호가 중복됩니다")
        findings[finding["id"]] = check_finding(finding, prefix, errors)
        grade = ANY_GRADE.search(finding["heading"])
        if grade:
            counts[GRADES.index(grade.group(1))] += 1
            order.append(GRADES.index(grade.group(1)))
    for line in doc.sections.get("지적 목록", []):
        if line.startswith("### ") and not FINDING_HEADING.match(line):
            errors.append(f"번호가 없는 지적 제목입니다: {line}")
    if order != sorted(order):
        errors.append("지적은 등급이 높은 순서로 적어야 합니다")
    if not doc.findings and not doc.says_no_finding:
        errors.append("지적이 0건이면 '지적 목록'에 '지적 없음'이라고 적어야 합니다")
    if doc.findings and [f["id"] for f in doc.findings] != [f"{prefix}-{i:02d}" for i in range(1, len(doc.findings) + 1)]:
        errors.append(f"번호는 {prefix}-01부터 빠짐없이 이어져야 합니다")

    summary = parse_summary(values, errors)
    if summary and summary != counts + [len(doc.findings)]:
        errors.append(f"요약 건수 {summary}가 지적 목록 {counts + [len(doc.findings)]}와 다릅니다")
    check_previous(doc, values, findings, errors, warnings)


def check_readme(doc, errors, warnings):
    if not re.match(r"^# 프로젝트 리뷰 종합 \(\d{4}-\d{2}-\d{2}\)$", doc.title or ""):
        errors.append("제목은 '# 프로젝트 리뷰 종합 (YYYY-MM-DD)' 형식이어야 합니다")
    values = check_header(doc, README_HEADER, errors)
    check_sections(doc, README_SECTIONS, errors)
    summary = parse_summary(values, errors)

    every_doc = area_docs(doc.path.parent)
    docs = {area: area_doc for area, area_doc in every_doc.items() if not area_doc.is_old_format}
    for area in sorted(set(every_doc) - set(docs)):
        warnings.append(f"{area}.md는 옛 형식이라 건수와 우선순위 대조에서 뺐습니다")
    listed = {}
    for row in table_rows(doc.sections.get("영역별 문서", [])):
        link = re.match(r"^\[(\w+)\.md\]\(\1\.md\)$", row[0])
        if link:
            listed[link.group(1)] = row[1:]
    total = [0] * 5
    for area, area_doc in docs.items():
        found = SUMMARY.match(dict(area_doc.header).get("요약", ""))
        if area not in listed:
            errors.append(f"'영역별 문서'에 [{area}.md]({area}.md) 행이 없습니다")
        if not found:
            errors.append(f"{area}.md의 요약을 읽을 수 없어 합계를 확인할 수 없습니다")
            continue
        if area in listed and listed[area] != list(found.groups()):
            errors.append(f"'영역별 문서'의 {area} 건수가 {area}.md의 요약과 다릅니다")
        total = [a + int(b) for a, b in zip(total, found.groups())]
    errors.extend(f"'영역별 문서'가 없는 문서 {area}.md를 가리킵니다" for area in sorted(set(listed) - set(every_doc)))
    if summary and summary != total:
        errors.append(f"요약 건수 {summary}가 영역 문서의 합계 {total}와 다릅니다")

    progress = {row[0]: row[2:] for row in table_rows(doc.sections.get("이전 지적 요약", [])) if len(row) == 5}
    for area, area_doc in docs.items():
        statuses = [row[1] for row in area_doc.previous_rows() if len(row) == 3]
        if progress.get(area) != [str(statuses.count(status)) for status in STATUSES]:
            errors.append(f"'이전 지적 요약'의 {area} 건수가 {area}.md의 표와 다릅니다")

    not_reviewed = "\n".join(doc.sections.get("이번에 보지 않은 영역", []))
    for area in AREAS:
        if area not in every_doc and area not in not_reviewed:
            errors.append(f"'이번에 보지 않은 영역'에 {area}가 없습니다")

    ranked = {
        number for row in table_rows(doc.sections.get("우선순위", [])) if len(row) > 1
        for number in re.findall(NUMBER, row[1])
    }
    numbers = set(all_findings(doc.path))
    errors.extend(f"'우선순위'가 없는 지적 {number}을 가리킵니다" for number in sorted(ranked - numbers))
    for area_doc in docs.values():
        for finding in area_doc.findings:
            grade = ANY_GRADE.search(finding["heading"])
            if grade and grade.group(1) in GRADES[:2] and finding["id"] not in ranked:
                errors.append(f"'우선순위'에 {grade.group(1)} 지적 {finding['id']}이 없습니다")


def progress_rows(path):
    rows = table_rows(Doc(path).sections.get("상태표", []))
    return [row for row in rows if row != PROGRESS_HEADER]


def progress_ids(row):
    return [number.strip() for number in row[1].split("=")] if len(row) > 1 else []


def find_previous_progress(path):
    today = review_dir(path)
    copies = sorted(today.glob("_prev-*"), reverse=True)
    dates = sorted((d for d in today.parent.iterdir() if DATE.match(d.name) and d.name < today.name), reverse=True)
    return next((d / PROGRESS_FILE for d in copies + dates if (d / PROGRESS_FILE).is_file()), None)


def finding_ids(folder):
    ids = set()
    for doc in area_docs(folder).values():
        ids |= {finding["id"] for finding in doc.findings}
        if doc.is_old_format:
            ids |= {match.group(1) for match in map(OLD_TABLE_FINDING.match, doc.lines) if match}
    return ids


def carried_ids(previous):
    """이전 상태표에서 완료가 아닌 행의 ID를 이번 상태표에 적을 이름으로 바꿔 돌려준다."""
    same_day = bool(PREV_DIR.match(previous.parent.name))
    renumbered = finding_ids(previous.parent)
    for row in progress_rows(previous):
        if len(row) != len(PROGRESS_HEADER) or row[3] == "완료":
            continue
        for number in progress_ids(row):
            kept = same_day and number not in renumbered
            yield number if LABEL.fullmatch(number) or kept else f"{label_prefix(previous)} {number}"


def check_progress(path, errors):
    doc = Doc(path)
    folder = review_dir(path).name
    if doc.title != f"# 리뷰 처리 상태 ({folder})":
        errors.append(f"제목은 '# 리뷰 처리 상태 ({folder})'여야 합니다")
    if PROGRESS_HEADER not in table_rows(doc.sections.get("상태표", [])):
        errors.append(f"'상태표' 절에 {PROGRESS_HEADER} 표가 있어야 합니다")
        return

    findings = finding_ids(path.parent)
    previous = find_previous_progress(path)
    carried = set(carried_ids(previous)) if previous else set()

    listed = []
    rows = progress_rows(path)
    if [row[0] for row in rows] != [str(index) for index in range(1, len(rows) + 1)]:
        errors.append("상태표의 순서는 1부터 빠짐없이 이어져야 합니다")
    for index, row in enumerate(rows, 1):
        listed.extend(progress_ids(row))
        if len(row) != len(PROGRESS_HEADER) or not row[2] or row[3] not in PROGRESS:
            errors.append(f"상태표의 {index}번째 행이 형식에 맞지 않습니다: {row}")
            continue
        if row[3] not in PROGRESS_WITHOUT_MEMO and row[4] in ("", "—"):
            errors.append(f"{row[1]}: '{row[3]}'에는 근거·메모가 필요합니다")
    errors.extend(f"상태표에 {number}이 중복됩니다" for number in sorted({x for x in listed if listed.count(x) > 1}))
    errors.extend(f"상태표에 {number}이 없습니다" for number in sorted(findings - set(listed)))
    errors.extend(
        f"상태표가 없는 지적 {number}을 가리킵니다" for number in listed
        if number not in findings and not EXTRA_ID.match(number) and number not in carried
    )

    linked = {label for finding in all_findings(path).values() for label in previous_labels_of(finding)}
    missing = carried - set(listed) - linked
    errors.extend(f"이전 상태표의 끝나지 않은 항목 '{label}'이 없습니다" for label in sorted(missing))


def check(path):
    path = Path(path)
    errors, warnings = [], []
    if not path.is_file():
        return [f"파일이 없습니다: {path}"], warnings
    if path.name == "README.md":
        check_readme(Doc(path), errors, warnings)
    elif path.name == PROGRESS_FILE:
        check_progress(path, errors)
    elif path.stem in AREAS and path.suffix == ".md":
        check_area(Doc(path), errors, warnings)
    else:
        errors.append(f"파일명은 README.md, {PROGRESS_FILE} 또는 {[area + '.md' for area in AREAS]} 중 하나여야 합니다")
    return errors, warnings


def main(args):
    if len(args) == 2 and args[0] == "--find-prev":
        previous = find_previous(args[1])
        print(display_path(previous) if previous else "없음")
        return 0
    if not args or args[0].startswith("-"):
        print(__doc__)
        return 2
    paths = []
    for arg in map(Path, args):
        paths.extend(sorted(arg.glob("*.md")) if arg.is_dir() else [arg])
    if not paths:
        print("검사할 문서가 없습니다")
        return 1
    failed = 0
    for path in paths:
        errors, warnings = check(path)
        failed += len(errors)
        print(f"{'실패' if errors else '통과'} {path}")
        for message in errors:
            print(f"  오류: {message}")
        for message in warnings:
            print(f"  경고: {message}")
    print(f"오류 {failed}건")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
