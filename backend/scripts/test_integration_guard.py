import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import integration_guard as guard

REPO_ROOT = Path(__file__).resolve().parents[2]
CEO_SERVICE = "backend/ceo-application/src/main/java/com/tastyhouse/application"
PRODUCT_DELETE = f"{CEO_SERVICE}/product/service/ProductDeleteService.java"
SHOP_OWNERSHIP = f"{CEO_SERVICE}/shop/service/ShopOwnershipValidator.java"
NOTICE = "backend/web-api/src/main/java/com/tastyhouse/webapi/notice/X.java"
WEB_PAYMENT = "backend/web-api/src/main/java/com/tastyhouse/webapi/payment/X.java"

DOMAIN = "backend/domain/src/main/java/com/tastyhouse/domain"
DELIVERY_TIP_CALCULATOR = f"{DOMAIN}/shop/model/ShopDeliveryTipCalculator.java"
DELIVERY_TIP_POLICY = f"{DOMAIN}/shop/model/DeliveryTipPolicy.java"
GEO_DISTANCE = f"{DOMAIN}/shared/geo/GeoDistance.java"
PRODUCT_MODEL = f"{DOMAIN}/product/model/Product.java"
WEB_SHOP_SERVICE = "backend/web-application/src/main/java/com/tastyhouse/application/shop/service"
SHOP_ORDER_CONTEXT = f"{WEB_SHOP_SERVICE}/ShopOrderContextService.java"
SHOP_LATEST_LIST = f"{WEB_SHOP_SERVICE}/ShopLatestListQueryService.java"
CEO_DELIVERY_TIP = f"{CEO_SERVICE}/shop/service/ShopDeliveryTipService.java"
CORE = "backend/application-core/src/main/java/com/tastyhouse/application"
JPA_MAIN = "backend/infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa"
PUBLIC_HOLIDAY_CALENDAR = f"{CORE}/holiday/service/PublicHolidayCalendar.java"
POINT_IN_POLYGON = f"{DOMAIN}/shared/geo/PointInPolygon.java"
MEMBER_DELIVERY_ADDRESS = f"{DOMAIN}/member/model/MemberDeliveryAddress.java"
MEMBER_DELIVERY_ADDRESS_LOAD_PORT = f"{CORE}/member/port/out/write/MemberDeliveryAddressLoadPort.java"
MEMBER_DELIVERY_ADDRESS_ENTITY = f"{JPA_MAIN}/member/persistence/MemberDeliveryAddressJpaEntity.java"
WEB_SHOP_ORDER_AVAILABILITY = f"{WEB_SHOP_SERVICE}/ShopOrderAvailabilityService.java"
CEO_SHOP_ORDER_AVAILABILITY = f"{CEO_SERVICE}/shop/service/ShopOrderAvailabilityDetailQueryService.java"
SCHEDULED_ORDER_SLOT_CALCULATOR = f"{DOMAIN}/shop/model/ScheduledOrderSlotCalculator.java"
ADMIN_SHOP_ORDER_NOTICE = (
    "backend/admin-application/src/main/java/com/tastyhouse/application/shop/service/ShopOrderNoticeHideService.java"
)

WEB = frozenset({guard.WEB})
WEB_CROSS = frozenset({guard.WEB, guard.CROSS})
CROSS = frozenset({guard.CROSS})
CEO = frozenset({guard.CEO})
ADMIN = frozenset({guard.ADMIN})
BATCH = frozenset({guard.BATCH})
ALL_APPS = guard.ALL_APPS
ALL_BATCH = guard.ALL_APPS | {guard.BATCH}
ALL_WITH_JPA = guard.ALL_APPS | {guard.JPA, guard.BATCH}
NONE = frozenset()


def real(path):
    return (REPO_ROOT / path).read_text(encoding="utf-8")


class TasksForTest(unittest.TestCase):

    def assert_tasks(self, path, expected, before=None, after="class X {}"):
        self.assertEqual(guard.tasks_for(path, before, after), expected, path)

    def test_package_keyword_samples(self):
        self.assert_tasks(WEB_PAYMENT, WEB_CROSS)
        self.assert_tasks(
            "backend/application-core/src/main/java/com/tastyhouse/application/coupon/X.java",
            ALL_BATCH | {guard.CROSS},
        )
        self.assert_tasks(
            "backend/infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa/point/X.java",
            ALL_WITH_JPA | {guard.CROSS},
        )
        self.assert_tasks(
            "backend/infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa/emailverification/X.java",
            ALL_WITH_JPA,
        )
        self.assert_tasks(
            "backend/infrastructure/tosspayments/src/main/java/com/tastyhouse/infrastructure/tosspayments/X.java",
            frozenset({guard.WEB, guard.ADMIN, guard.BATCH, guard.CROSS}),
        )

    def test_unrelated_package_without_token_is_not_target(self):
        self.assert_tasks(NOTICE, NONE)

    def test_ownership_token_in_real_ceo_files(self):
        self.assert_tasks(PRODUCT_DELETE, CEO, before=None, after=real(PRODUCT_DELETE))
        self.assert_tasks(SHOP_OWNERSHIP, CEO, before=None, after=real(SHOP_OWNERSHIP))

    def test_removed_ownership_call_is_detected_from_before_content(self):
        before = "class X { void f() { shopOwnershipValidator.validateOwnership(1L, 2L); } }"
        self.assert_tasks(NOTICE, WEB, before=before, after="class X { void f() { } }")

    def test_deleted_file_uses_before_content(self):
        self.assert_tasks(NOTICE, WEB, before="throw ACCESS_DENIED;", after=None)

    def test_ownership_token_ignored_for_non_java(self):
        self.assert_tasks("backend/web-api/src/main/resources/x.yml", NONE, after="ACCESS_DENIED")

    def test_batch_payment_maps_to_batch(self):
        self.assert_tasks(
            "backend/batch-application/src/main/java/com/tastyhouse/application/payment/X.java", BATCH
        )

    def test_batch_rank_is_not_target(self):
        self.assert_tasks(
            "backend/batch-application/src/main/java/com/tastyhouse/application/rank/X.java", NONE
        )

    def test_batch_integration_assets(self):
        self.assert_tasks(
            "backend/batch-module/src/test/java/com/tastyhouse/batch/integration/order/X.java", BATCH
        )
        self.assert_tasks("backend/batch-module/src/test/resources/application-integration.yml", BATCH)
        self.assert_tasks("backend/batch-module/build.gradle", BATCH)

    def test_prerequisites(self):
        self.assert_tasks("backend/schema.sql", ALL_BATCH | CROSS)
        self.assert_tasks("backend/web-api/build.gradle", WEB)
        self.assert_tasks("backend/infrastructure/jpa/build.gradle", ALL_WITH_JPA)

    def test_integration_assets(self):
        self.assert_tasks(
            "backend/ceo-api/src/test/java/com/tastyhouse/ceoapi/integration/shop/X.java", CEO
        )
        self.assert_tasks("backend/web-api/src/test/resources/application-integration.yml", WEB)
        self.assert_tasks(
            "backend/infrastructure/jpa/src/test/java/com/tastyhouse/infrastructure/jpa/shop/XIntegrationTest.java",
            ALL_WITH_JPA,
        )

    def test_whole_modules(self):
        self.assert_tasks("backend/security-core/src/main/java/com/tastyhouse/securitycore/Jwt.java", ALL_APPS)
        self.assert_tasks("backend/security-module/build.gradle", ALL_APPS)
        self.assert_tasks(
            "backend/api-common-module/src/main/java/com/tastyhouse/apicommon/payment/X.java",
            ALL_APPS | {guard.CROSS},
        )

    def test_core_payment_change_includes_cross_app(self):
        self.assert_tasks(
            "backend/application-core/src/main/java/com/tastyhouse/application/payment/service/X.java",
            ALL_BATCH | {guard.CROSS},
        )

    def test_reservation_change_excludes_cross_app(self):
        self.assert_tasks("backend/web-api/src/main/java/com/tastyhouse/webapi/reservation/X.java", WEB)

    def test_cross_app_module_maps_only_to_cross(self):
        self.assert_tasks(
            "backend/cross-app-integration-test/src/test/java/com/tastyhouse/crossapp/support/AppProcess.java", CROSS
        )
        self.assert_tasks("backend/cross-app-integration-test/build.gradle", CROSS)

    def test_cross_app_runs_last(self):
        self.assertEqual(guard.TASK_ORDER[-1], guard.CROSS)

    def test_markdown_is_never_target(self):
        self.assert_tasks("docs/x.md", NONE)
        self.assert_tasks("backend/web-api/AGENTS.md", NONE)
        self.assert_tasks("backend/security-core/AGENTS.md", NONE)

    def test_frontend_is_not_target(self):
        self.assert_tasks("frontend/web/src/app/payment/page.tsx", NONE)

    def test_delivery_tip_domain_files_are_targets(self):
        self.assert_tasks(DELIVERY_TIP_CALCULATOR, ALL_BATCH)
        self.assert_tasks(DELIVERY_TIP_POLICY, ALL_BATCH)
        self.assert_tasks(GEO_DISTANCE, ALL_BATCH)

    def test_product_package_is_target(self):
        self.assert_tasks(PRODUCT_MODEL, ALL_BATCH)
        self.assert_tasks(
            "backend/web-application/src/main/java/com/tastyhouse/application/product/X.java", WEB
        )
        self.assert_tasks(
            "backend/admin-application/src/main/java/com/tastyhouse/application/product/X.java", ADMIN
        )
        self.assert_tasks(
            "backend/infrastructure/jpa/src/main/java/com/tastyhouse/infrastructure/jpa/product/X.java",
            ALL_WITH_JPA,
        )

    def test_order_context_and_ceo_tip_service_are_targets(self):
        self.assert_tasks(SHOP_ORDER_CONTEXT, WEB)
        self.assert_tasks(CEO_DELIVERY_TIP, CEO, before=None, after=real(CEO_DELIVERY_TIP))

    def test_unrelated_shop_file_is_not_target(self):
        self.assert_tasks(SHOP_LATEST_LIST, NONE)
        self.assert_tasks("frontend/ceo/src/app/product/page.tsx", NONE)

    def test_delivery_tip_input_files_are_targets(self):
        self.assert_tasks(PUBLIC_HOLIDAY_CALENDAR, ALL_BATCH)
        self.assert_tasks(POINT_IN_POLYGON, ALL_BATCH)
        self.assert_tasks(MEMBER_DELIVERY_ADDRESS, ALL_BATCH)
        self.assert_tasks(MEMBER_DELIVERY_ADDRESS_LOAD_PORT, ALL_BATCH)
        self.assert_tasks(MEMBER_DELIVERY_ADDRESS_ENTITY, ALL_WITH_JPA)
        self.assert_tasks(WEB_SHOP_ORDER_AVAILABILITY, WEB)
        self.assert_tasks(CEO_SHOP_ORDER_AVAILABILITY, CEO)
        self.assert_tasks(SCHEDULED_ORDER_SLOT_CALCULATOR, ALL_BATCH)

    def test_delivery_tip_input_paths_exist(self):
        for path in (
            PUBLIC_HOLIDAY_CALENDAR,
            POINT_IN_POLYGON,
            MEMBER_DELIVERY_ADDRESS,
            MEMBER_DELIVERY_ADDRESS_LOAD_PORT,
            MEMBER_DELIVERY_ADDRESS_ENTITY,
            WEB_SHOP_ORDER_AVAILABILITY,
            CEO_SHOP_ORDER_AVAILABILITY,
            SCHEDULED_ORDER_SLOT_CALCULATOR,
            ADMIN_SHOP_ORDER_NOTICE,
        ):
            self.assertTrue((REPO_ROOT / path).is_file(), path)

    def test_neighbor_shop_file_without_money_token_is_not_target(self):
        self.assert_tasks(ADMIN_SHOP_ORDER_NOTICE, NONE)


def sh(root, *args):
    return subprocess.run(["git", *args], cwd=root, check=True, capture_output=True, text=True)


class StampTest(unittest.TestCase):

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = self.temp.name
        sh(self.root, "init", "-q")
        sh(self.root, "config", "user.email", "guard@example.com")
        sh(self.root, "config", "user.name", "guard")
        sh(self.root, "config", "commit.gpgsign", "false")
        self.write(WEB_PAYMENT, "class X {}\n")
        self.write(NOTICE, "class N {}\n")
        sh(self.root, "add", "-A")
        sh(self.root, "commit", "-q", "-m", "init")
        self.gradle_calls = []

    def tearDown(self):
        self.temp.cleanup()

    def write(self, path, text):
        file = Path(self.root) / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(text, encoding="utf-8")

    def gradle(self, exit_code, side_effect=None):
        def runner(root, tasks, env):
            self.gradle_calls.append(tasks)
            if side_effect:
                side_effect()
            return exit_code
        return runner

    def run_guard(self, exit_code=0, side_effect=None, docker=True):
        return guard.command_run(
            self.root,
            gradle=self.gradle(exit_code, side_effect),
            docker_check=lambda env: docker,
            environ={},
        )

    def stamp_lines(self):
        file = guard.stamp_path(self.root)
        return file.read_text(encoding="utf-8").splitlines() if file.exists() else []

    def test_no_target_skips_gradle(self):
        self.write(NOTICE, "class N { int a; }\n")
        self.assertEqual(self.run_guard(), 0)
        self.assertEqual(self.gradle_calls, [])
        sh(self.root, "add", "-A")
        self.assertEqual(guard.command_check(self.root), 0)

    def test_stamp_then_check_passes(self):
        self.write(WEB_PAYMENT, "class X { int a; }\n")
        self.assertEqual(self.run_guard(), 0)
        self.assertEqual(self.gradle_calls, [[guard.WEB, guard.CROSS]])
        self.assertEqual(len(self.stamp_lines()), 1)
        sh(self.root, "add", "-A")
        self.assertEqual(guard.command_check(self.root), 0)

    def test_check_rejects_without_stamp(self):
        self.write(WEB_PAYMENT, "class X { int a; }\n")
        sh(self.root, "add", "-A")
        self.assertEqual(guard.command_check(self.root), 1)

    def test_changed_blob_after_stamp_is_rejected(self):
        self.write(WEB_PAYMENT, "class X { int a; }\n")
        self.assertEqual(self.run_guard(), 0)
        self.write(WEB_PAYMENT, "class X { int b; }\n")
        sh(self.root, "add", "-A")
        self.assertEqual(guard.command_check(self.root), 1)

    def test_deleted_stamp_allows_staged_deletion(self):
        (Path(self.root) / WEB_PAYMENT).unlink()
        self.assertEqual(self.run_guard(), 0)
        self.assertIn(f"{guard.DELETED}\t{WEB_PAYMENT}", self.stamp_lines())
        sh(self.root, "add", "-A")
        self.assertEqual(guard.command_check(self.root), 0)

    def test_partial_staging_is_rejected(self):
        self.write(WEB_PAYMENT, "class X {\n int a;\n}\n")
        sh(self.root, "add", "-A")
        self.write(WEB_PAYMENT, "class X {\n int a;\n int b;\n}\n")
        self.assertEqual(self.run_guard(), 0)
        self.assertEqual(guard.command_check(self.root), 1)

    def test_failed_gradle_records_nothing(self):
        self.write(WEB_PAYMENT, "class X { int a; }\n")
        self.assertEqual(self.run_guard(exit_code=1), 1)
        self.assertEqual(self.stamp_lines(), [])

    def test_docker_down_returns_2_without_gradle(self):
        self.write(WEB_PAYMENT, "class X { int a; }\n")
        self.assertEqual(self.run_guard(docker=False), 2)
        self.assertEqual(self.gradle_calls, [])
        self.assertEqual(self.stamp_lines(), [])

    def test_change_during_test_returns_3(self):
        self.write(WEB_PAYMENT, "class X { int a; }\n")
        code = self.run_guard(side_effect=lambda: self.write(WEB_PAYMENT, "class X { int c; }\n"))
        self.assertEqual(code, 3)
        self.assertEqual(self.stamp_lines(), [])

    def test_untracked_target_is_included(self):
        new_file = "backend/web-api/src/main/java/com/tastyhouse/webapi/order/New.java"
        self.write(new_file, "class New {}\n")
        self.assertIn(new_file, guard.affected(self.root, staged=False))

    def test_removed_ownership_call_in_staged_mode(self):
        self.write(NOTICE, "class N { void f() { shopOwnershipValidator.validateOwnership(1L, 2L); } }\n")
        sh(self.root, "add", "-A")
        sh(self.root, "commit", "-q", "-m", "with validator")
        self.write(NOTICE, "class N { void f() { } }\n")
        sh(self.root, "add", "-A")
        self.assertEqual(guard.affected(self.root, staged=True), {NOTICE: WEB})


class DockerEnvTest(unittest.TestCase):

    def test_existing_docker_host_is_respected(self):
        env = guard.docker_env({"DOCKER_HOST": "unix:///nonexistent"})
        self.assertEqual(env["DOCKER_HOST"], "unix:///nonexistent")
        self.assertNotIn("TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE", env)


if __name__ == "__main__":
    unittest.main()
