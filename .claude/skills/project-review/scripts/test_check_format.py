import re
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import check_format as cf

SKILL = Path(__file__).resolve().parents[1]


def finding(number, grade="HIGH", previous="신규"):
    return f"""### {number}. [{grade}] 문제
- **확신도**: 재확인 (재현 없음)
- **이전 리뷰**: {previous}
- **근거**:
  - `a/B.java` · `c`
- **영향**: 피해
- **개선 방향**: 방향
- **작업 크기**: 작음
"""


def area_doc(date, findings, rows=None, prev="없음", area="backend"):
    counts = [sum(f"[{g}]" in f for f in findings) for g in cf.GRADES]
    table = "비교 대상 없음"
    if rows is not None:
        table = "| 이전 번호 | 상태 | 이번 번호 또는 근거 |\n|---|---|---|\n" + "\n".join(rows)
    return f"""# {area} 프로젝트 리뷰 ({date})

- **작성일**: {date}
- **기준 커밋**: `abcdef123`
- **미커밋 변경**: 없음
- **범위**: 전체
- **하지 않은 것**: 빌드
- **비교 대상**: {prev}
- **요약**: CRITICAL {counts[0]} · HIGH {counts[1]} · MEDIUM {counts[2]} · LOW {counts[3]} (총 {len(findings)}건)

결론.

## 지적 목록

{chr(10).join(findings) or "지적 없음"}

## 이전 지적 처리

{table}

## 문제없던 영역

없음

## 확인하지 못한 것

없음
"""


README = """# 프로젝트 리뷰 종합 (2027-02-01)

- **작성일**: 2027-02-01
- **기준 커밋**: `abcdef123`
- **미커밋 변경**: 없음
- **요약**: CRITICAL 0 · HIGH 1 · MEDIUM 0 · LOW 0 (총 1건)

## 영역별 문서

| 문서 | CRITICAL | HIGH | MEDIUM | LOW | 총 |
|---|---|---|---|---|---|
| [backend.md](backend.md) | 0 | 1 | 0 | 0 | 1 |

## 우선순위

| 순위 | 지적 | 문제와 영향 | 작업 크기 |
|---|---|---|---|
| 1 | [BE-01](backend.md) | 문제 | 작음 |

## 이전 지적 요약

| 영역 | 비교 대상 | 해결 | 잔존 | 미확인 |
|---|---|---|---|---|
| backend | 없음 | 0 | 0 | 0 |

## 이번에 보지 않은 영역

- frontend, security, ops — 요청 범위 밖
"""


class CheckFormatTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name) / "docs" / "review"

    def write(self, relative, text):
        path = self.root / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        return path

    def errors(self, path):
        return cf.check(path)[0]

    def assert_error(self, path, text):
        self.assertTrue(any(text in e for e in self.errors(path)), self.errors(path))

    def first(self, text=None):
        return self.write("2027-02-01/backend.md", text or area_doc("2027-02-01", [finding("BE-01"), finding("BE-02", "LOW")]))

    def second(self, findings, rows):
        return self.write("2027-03-01/backend.md", area_doc("2027-03-01", findings, rows, "docs/review/2027-02-01/backend.md"))

    def test_valid_documents_pass(self):
        self.assertEqual([], self.errors(self.first()))
        self.assertEqual([], self.errors(self.write("2027-02-01/frontend.md", area_doc("2027-02-01", [], area="frontend"))))

    def test_reports_all_structure_errors(self):
        base = area_doc("2027-02-01", [finding("BE-01")])
        cases = [
            ("## 문제없던 영역\n\n없음\n", "", "절은"),
            ("[HIGH] 문제", "문제", "등급이 없습니다"),
            ("[HIGH] 문제", "[SEVERE] 문제", "등급이 없습니다"),
            ("HIGH 1 ·", "HIGH 2 ·", "요약 건수"),
            ("**영향**", "**왜 문제인가**", "항목은"),
            ("작음", "한나절", "작업 크기"),
            ("재확인 (재현 없음)", "높음", "확신도"),
            ("- **작성일**: 2027-02-01", "- **작성일**: 2026-10-08", "폴더 날짜"),
            ("BE-01", "B1", "제목은"),
            ("### BE-01. [HIGH] 문제", "### [HIGH] 문제", "번호가 없는 지적"),
            ("- **영향**: 피해", "- **영향**:", "비어 있습니다"),
        ]
        for old, new, message in cases:
            with self.subTest(new=new, message=message):
                self.assertIn(old, base)
                self.assert_error(self.first(base.replace(old, new)), message)

    def test_duplicate_number_and_order(self):
        self.assert_error(self.first(area_doc("2027-02-01", [finding("BE-01"), finding("BE-01")])), "중복")
        self.assert_error(self.first(area_doc("2027-02-01", [finding("BE-01", "LOW"), finding("BE-02")])), "높은 순서")

    def test_no_finding_must_be_declared(self):
        self.assert_error(self.first(area_doc("2027-02-01", []).replace("지적 없음", "없음")), "지적 없음")

    def test_every_previous_finding_needs_a_row(self):
        self.first()
        linked = finding("BE-01", previous="2027-02-01 BE-01")
        path = self.second([linked], ["| 2027-02-01 BE-01 | 잔존 | BE-01 |"])
        self.assert_error(path, "'2027-02-01 BE-02'이 없습니다")
        path = self.second([linked], ["| 2027-02-01 BE-01 | 잔존 | BE-01 |", "| 2027-02-01 BE-02 | 해결 | 제거됨 |"])
        self.assertEqual([], self.errors(path))

    def test_unresolved_row_is_carried_over(self):
        self.first()
        self.second([], ["| 2027-02-01 BE-01 | 미확인 | 시간 부족 |", "| 2027-02-01 BE-02 | 해결 | 제거됨 |"])
        prev = "docs/review/2027-03-01/backend.md"
        path = self.write("2027-04-01/backend.md", area_doc("2027-04-01", [], [], prev))
        self.assertEqual(["이전 지적 처리 표에 '2027-02-01 BE-01'이 없습니다"], self.errors(path))
        path = self.write("2027-04-01/backend.md", area_doc("2027-04-01", [], ["| 2027-02-01 BE-01 | 해결 | 제거됨 |"], prev))
        self.assertEqual([], self.errors(path))

    def test_row_and_finding_must_point_to_each_other(self):
        self.first(area_doc("2027-02-01", [finding("BE-01")]))
        self.assert_error(self.second([finding("BE-01")], ["| 2027-02-01 BE-01 | 잔존 | BE-01 |"]), "그 번호가 없습니다")
        self.assert_error(self.second([], ["| 2027-02-01 BE-01 | 잔존 | SEC-03 |"]), "없는 지적 SEC-03")

    def test_links_are_checked_in_both_directions(self):
        self.first(area_doc("2027-02-01", [finding("BE-01")]))
        linked = finding("BE-01", previous="2027-02-01 BE-01")
        for row in ("해결 | 제거됨", "잔존 | 그대로다"):
            with self.subTest(row=row):
                self.assert_error(self.second([linked], [f"| 2027-02-01 BE-01 | {row} |"]), "가리키지 않습니다")
        unknown = finding("BE-01", previous="2027-02-01 BE-77")
        self.assert_error(self.second([unknown], ["| 2027-02-01 BE-01 | 해결 | 제거됨 |"]), "이전 문서에 없는 지적")
        self.assert_error(self.second([finding("BE-01")], ["| 2027-02-01 BE-01 | 잔존 | **BE-01** |"]), "그 번호가 없습니다")
        self.assert_error(self.second([linked], ["| 2027-02-01 BE-01 | 잔존 | BE-01, BE-09 |"]), "없는 지적 BE-09")

    def test_merged_findings_and_resolved_reason(self):
        self.first()
        merged = finding("BE-01", previous="2027-02-01 BE-01, 2027-02-01 BE-02")
        rows = ["| 2027-02-01 BE-01 | 잔존 | BE-01 |", "| 2027-02-01 BE-02 | 잔존 | BE-01. HIGH로 올림 |"]
        self.assertEqual([], self.errors(self.second([merged], rows)))
        rows = ["| 2027-02-01 BE-01 | 해결 | BE-01의 메서드가 삭제됨 |", "| 2027-02-01 BE-02 | 해결 | 제거됨 |"]
        self.assertEqual([], self.errors(self.second([], rows)))

    def test_finding_moved_to_another_area(self):
        self.first(area_doc("2027-02-01", [finding("BE-01")]))
        path = self.second([], ["| 2027-02-01 BE-01 | 잔존 | SEC-01 |"])
        for previous, expected in (("신규", 1), ("2027-02-01 BE-01", 0)):
            security = self.write(
                "2027-03-01/security.md",
                area_doc("2027-03-01", [finding("SEC-01", previous=previous)], area="security"),
            )
            self.assertEqual(expected, len(self.errors(path)))
            self.assertEqual([], self.errors(security))

    def test_bold_text_outside_findings_is_not_a_finding(self):
        text = area_doc("2027-02-01", [finding("BE-01")])
        text = text.replace("## 문제없던 영역\n\n없음", "## 문제없던 영역\n\n- **S3 업로드**: 확인\n- **SHA-256 해시**: 확인")
        self.assertEqual([], self.errors(self.first(text)))

    def test_damaged_document_is_skipped(self):
        first = self.first()
        self.write("2027-02-15/backend.md", "## 6. 피드백\n- 잘린 문서\n")
        self.assertEqual(first.resolve(), cf.find_previous(self.root / "2027-03-01/backend.md").resolve())
        self.assertIsNone(cf.find_previous(self.root / "2027-02-01/backend.md"))

    def test_partial_review_keeps_other_areas_comparable(self):
        self.write("2027-02-01/ops.md", area_doc("2027-02-01", [finding("OPS-01")], area="ops"))
        self.write("2027-03-01/backend.md", area_doc("2027-03-01", []))
        self.assertEqual("2027-02-01", cf.find_previous(self.root / "2027-04-01/ops.md").parent.name)

    def test_wrong_comparison_target_fails(self):
        self.first(area_doc("2027-02-01", [finding("BE-01")]))
        path = self.write("2027-03-01/backend.md", area_doc("2027-03-01", []))
        self.assert_error(path, "비교 대상은 가장 최근 문서인 docs/review/2027-02-01/backend.md")

    def test_same_day_review_uses_copy(self):
        self.write("2027-02-01/_prev-1430/backend.md", area_doc("2027-02-01", [finding("BE-01")]))
        prev = "docs/review/2027-02-01/_prev-1430/backend.md"
        row = "| 2027-02-01(1430) BE-01 | 해결 | 제거됨 |"
        self.assertEqual([], self.errors(self.first(area_doc("2027-02-01", [], [row], prev))))

    def test_old_format_warns_and_still_compares(self):
        self.write("2027-01-01/backend.md", "# 분석\n## B1. 문제\n- 근거\n")
        path = self.write("2027-02-01/backend.md", area_doc("2027-02-01", [], [], "docs/review/2027-01-01/backend.md"))
        errors, warnings = cf.check(path)
        self.assertEqual(["이전 지적 처리 표에 '2027-01-01 B1'이 없습니다"], errors)
        self.assertEqual(1, len(warnings))

    def test_readme(self):
        self.first(area_doc("2027-02-01", [finding("BE-01")]))
        self.assertEqual([], self.errors(self.write("2027-02-01/README.md", README)))
        cases = [
            ("HIGH 1 ·", "HIGH 3 ·", "합계"),
            ("| 0 | 1 | 0 | 0 | 1 |", "| 0 | 2 | 0 | 0 | 2 |", "backend 건수"),
            ("[BE-01](backend.md)", "[BE-09](backend.md)", "없는 지적 BE-09"),
            ("[BE-01](backend.md)", "없음", "HIGH 지적 BE-01"),
            ("security, ", "", "security"),
            ("없음 | 0 | 0 | 0 |", "없음 | 9 | 0 | 0 |", "이전 지적 요약"),
            ("| 1 | [BE-01](backend.md) | 문제 |", "| 1 | 없음 | BE-01과 함께 고친다 |", "HIGH 지적 BE-01"),
        ]
        for old, new, message in cases:
            with self.subTest(message=message):
                self.assertIn(old, README)
                self.assert_error(self.write("2027-02-01/README.md", README.replace(old, new)), message)

    def test_readme_may_mention_previous_numbers(self):
        self.first(area_doc("2027-02-01", [finding("BE-01")]))
        text = README.replace("| 문제 |", "| 2027-01-01 BE-07에서 이어짐 |")
        self.assertEqual([], self.errors(self.write("2027-02-01/README.md", text)))

    def test_readme_ignores_old_format_siblings(self):
        self.first(area_doc("2027-02-01", [finding("BE-01")]))
        self.write("2027-02-01/frontend.md", "# 분석\n## F1. [CRITICAL] 문제\n- 근거\n")
        errors, warnings = cf.check(self.write("2027-02-01/README.md", README))
        self.assertEqual([], errors)
        self.assertEqual(1, len(warnings))

    def test_templates_match_checker(self):
        for name, header, sections in (
            ("template-area.md", cf.AREA_HEADER + cf.FIELDS, cf.AREA_SECTIONS),
            ("template-readme.md", cf.README_HEADER, cf.README_SECTIONS),
        ):
            with self.subTest(name=name):
                block = re.search(r"```markdown\n(.*?)```", (SKILL / name).read_text(encoding="utf-8"), re.S).group(1)
                self.assertEqual(header, re.findall(r"^- \*\*([^*]+)\*\*:", block, re.M))
                self.assertEqual(sections, re.findall(r"^## (.+)$", block, re.M))

    def test_template_example_passes(self):
        text = (SKILL / "template-area.md").read_text(encoding="utf-8")
        example = re.search(r"```markdown\n(### BE-01\. \[HIGH\].*?)```", text, re.S).group(1)
        self.assertEqual([], self.errors(self.first(area_doc("2027-02-01", [example]))))



def status_doc(date, rows):
    table = "\n".join(f"| {i} | {number} | 제목 | {state} | {memo} |" for i, (number, state, memo) in enumerate(rows, 1))
    return f"""# 리뷰 처리 상태 ({date})

## 상태표

| 순서 | ID | 제목 | 상태 | 근거·메모 |
|---|---|---|---|---|
{table}
"""


class ProgressTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / "docs" / "review"

    def write(self, relative, text):
        path = self.root / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        return path

    def errors(self, rows, date="2027-02-01"):
        return cf.check(self.write(f"{date}/STATUS.md", status_doc(date, rows)))[0]

    def review(self, date="2027-02-01", previous="신규"):
        self.write(f"{date}/backend.md", area_doc(date, [finding("BE-01", previous=previous), finding("BE-02")]))

    def test_template_header_matches_script(self):
        template = (SKILL / "template-status.md").read_text(encoding="utf-8")
        self.assertIn("| " + " | ".join(cf.PROGRESS_HEADER) + " |", template)

    def test_command_defines_every_state(self):
        command = (SKILL.parents[1] / "commands" / "task-review-item.md").read_text(encoding="utf-8")
        for state in cf.PROGRESS:
            self.assertIn(f"| `{state}` |", command)

    def test_valid(self):
        self.review()
        self.assertEqual([], self.errors([("BE-01 = BE-02", "대기", "—"), ("X1", "완료", "근거")]))

    def test_missing_duplicate_and_unknown(self):
        self.review()
        errors = self.errors([("BE-01", "대기", "—"), ("BE-01", "대기", "—"), ("BE-09", "대기", "—")])
        self.assertIn("상태표에 BE-02이 없습니다", errors)
        self.assertIn("상태표에 BE-01이 중복됩니다", errors)
        self.assertIn("상태표가 없는 지적 BE-09을 가리킵니다", errors)

    def test_unknown_state_and_missing_memo(self):
        self.review()
        errors = self.errors([("BE-01", "끝", "—"), ("BE-02", "보류", "—")])
        self.assertTrue(any("1번째 행" in error for error in errors))
        self.assertIn("BE-02: '보류'에는 근거·메모가 필요합니다", errors)

    def test_old_format_table_finding(self):
        self.write("2027-02-01/security.md", "# 보안\n\n### H1. 문제\n\n## Low\n\n| # | 내용 |\n|---|---|\n| L1 | 문제 |\n")
        self.assertEqual(["상태표에 L1이 없습니다"], self.errors([("H1", "대기", "—")]))

    def test_carry_over_from_previous_date(self):
        self.write("2027-01-01/STATUS.md", status_doc("2027-01-01", [
            ("B1", "대기", "—"), ("B2", "완료", "근거"), ("X1", "보류", "사유")]))
        self.review(previous="2027-01-01 B1")
        rows = [("BE-01", "대기", "—"), ("BE-02", "대기", "—")]
        self.assertEqual(["이전 상태표의 끝나지 않은 항목 '2027-01-01 X1'이 없습니다"], self.errors(rows))
        self.assertEqual([], self.errors(rows + [("2027-01-01 X1", "보류", "사유")]))

    def test_same_day_partial_review_keeps_other_rows(self):
        self.review()
        self.write("2027-02-01/_prev-1430/backend.md", area_doc("2027-02-01", [finding("BE-01")]))
        self.write("2027-02-01/_prev-1430/STATUS.md", status_doc("2027-02-01", [
            ("BE-01", "대기", "—"), ("X1", "대기", "—")]))
        rows = [("BE-01", "대기", "—"), ("BE-02", "대기", "—")]
        self.assertEqual(
            ["이전 상태표의 끝나지 않은 항목 '2027-02-01(1430) BE-01'이 없습니다",
             "이전 상태표의 끝나지 않은 항목 'X1'이 없습니다"], self.errors(rows))
        self.assertEqual([], self.errors(rows + [("X1", "대기", "—"), ("2027-02-01(1430) BE-01", "대기", "—")]))

    def test_same_day_partial_review_of_old_format(self):
        old = "# 옛 문서\n\n## B1. 문제\n"
        self.write("2027-02-01/_prev-1430/backend.md", old)
        self.write("2027-02-01/_prev-1430/STATUS.md", status_doc("2027-02-01", [
            ("B1", "대기", "—"), ("F1", "대기", "—")]))
        self.write("2027-02-01/frontend.md", old.replace("B1", "F1"))
        self.review()
        rows = [("BE-01", "대기", "—"), ("BE-02", "대기", "—"), ("F1", "대기", "—")]
        self.assertEqual([], self.errors(rows + [("2027-02-01(1430) B1", "대기", "—")]))
        self.assertIn("상태표가 없는 지적 B1을 가리킵니다", self.errors(rows + [("B1", "대기", "—")]))

    def test_unknown_dated_id(self):
        self.review()
        rows = [("BE-01", "대기", "—"), ("BE-02", "대기", "—"), ("2020-01-01 B99", "대기", "—")]
        self.assertEqual(["상태표가 없는 지적 2020-01-01 B99을 가리킵니다"], self.errors(rows))

    def test_extra_id_becomes_finding(self):
        self.write("2027-01-01/backend.md", area_doc("2027-01-01", [finding("BE-01")]))
        self.write("2027-01-01/STATUS.md", status_doc("2027-01-01", [("BE-01", "완료", "근거"), ("X1", "대기", "—")]))
        path = self.write("2027-02-01/backend.md", area_doc(
            "2027-02-01", [finding("BE-01", previous="2027-01-01 X1")],
            ["| 2027-01-01 BE-01 | 해결 | 근거 |"], "docs/review/2027-01-01/backend.md"))
        self.assertEqual([], cf.check(path)[0])
        self.assertEqual([], self.errors([("BE-01", "대기", "—")]))


if __name__ == "__main__":
    unittest.main()
