package com.tastyhouse.application.shop.service;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.tastyhouse.domain.ceo.vo.CeoId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.shared.model.ApprovalStatus;
import com.tastyhouse.domain.shop.model.ProhibitedWord;
import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.model.ShopBookmark;
import com.tastyhouse.domain.shop.model.ShopCeoAssignmentActionType;
import com.tastyhouse.domain.shop.model.ShopCeoAssignmentHistory;
import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.model.ShopImageChangeRequest;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shop.port.out.write.ProhibitedWordLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopBookmarkLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopBookmarkSavePort;
import com.tastyhouse.application.shop.port.out.write.ShopImageChangeRequestLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopImageChangeRequestSavePort;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopSavePort;
import com.tastyhouse.testsupport.shop.service.RecordingShopCeoAssignmentHistorySavePort;
import com.tastyhouse.testsupport.shop.service.RecordingShopChangeHistorySavePort;
import com.tastyhouse.testsupport.shop.service.RecordingShopRequestIndexPersistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class ShopLifecycleServiceTest {

    private static final Long ADMIN_ID = 99L;
    private static final Long CEO_ID = 7L;
    private static final Long STATION_ID = 3L;
    private static final String PHONE_NUMBER = "02-1234-5678";

    private RecordingShopCeoAssignmentHistorySavePort assignmentHistorySavePort;
    private FakeShopPersistence fakeShopPersistence;
    private ShopPhoneNumberService shopPhoneNumberService;
    private ShopLifecycleService shopLifecycleService;

    @BeforeEach
    void setUp() {
        assignmentHistorySavePort = new RecordingShopCeoAssignmentHistorySavePort();
        ShopChangeHistoryRecorder changeHistoryRecorder =
            new ShopChangeHistoryRecorder(new RecordingShopChangeHistorySavePort());
        fakeShopPersistence = new FakeShopPersistence();
        FakeShopBookmarkPersistence fakeShopBookmarkPersistence = new FakeShopBookmarkPersistence();
        FakeShopImageChangeRequestPersistence fakeShopImageChangeRequestPersistence = new FakeShopImageChangeRequestPersistence();
        FakeShopPersistence imageApprovalShopPersistence = new FakeShopPersistence();
        RecordingShopRequestIndexPersistence recordingShopRequestIndexPersistence = new RecordingShopRequestIndexPersistence();
        shopPhoneNumberService = mock(ShopPhoneNumberService.class);
        shopLifecycleService = new ShopLifecycleService(
            fakeShopPersistence,
            fakeShopPersistence,
            null,
            null,
            fakeShopBookmarkPersistence,
            fakeShopBookmarkPersistence,
            id -> true,
            new ShopImageApprovalService(
                fakeShopImageChangeRequestPersistence,
                fakeShopImageChangeRequestPersistence,
                imageApprovalShopPersistence,
                imageApprovalShopPersistence,
                changeHistoryRecorder,
                new ShopRequestIndexRecorder(recordingShopRequestIndexPersistence, recordingShopRequestIndexPersistence)
            ),
            new ProhibitedWordValidator(new FakeProhibitedWordLoadPort()),
            changeHistoryRecorder,
            new ShopCeoAssignmentRecorder(assignmentHistorySavePort),
            shopPhoneNumberService
        );
    }

    @Test
    @DisplayName("점주를 지정해 등록하면 GRANT 이력 1행이 남는다")
    void createShop_withCeo_recordsGrant() {
        Shop shop = createShop(CEO_ID);

        assertThat(assignmentHistorySavePort.saved()).hasSize(1);
        ShopCeoAssignmentHistory history = assignmentHistorySavePort.saved().getFirst();
        assertThat(history.getActionType()).isEqualTo(ShopCeoAssignmentActionType.GRANT);
        assertThat(history.getCeoId()).isEqualTo(CeoId.of(CEO_ID));
        assertThat(history.getShopId()).isEqualTo(shop.getShopId());
        assertThat(history.getActorAdminId()).isEqualTo(ADMIN_ID);
    }

    @Test
    @DisplayName("점주 없이 등록하면 접근권한 이력을 남기지 않는다")
    void createShop_withoutCeo_recordsNothing() {
        createShop(null);

        assertThat(assignmentHistorySavePort.saved()).isEmpty();
    }

    @Test
    @DisplayName("가게를 저장하는 변경은 모두 잠금 조회로만 읽는다")
    void shopChanges_loadShopWithLockOnly() {
        ShopId shopId = createShop(CEO_ID).getShopId();
        ShopChangeActor actor = ShopChangeActor.ceo(CEO_ID);

        shopLifecycleService.updateShop(
            ADMIN_ID,
            shopId,
            STATION_ID,
            "맛있는 분식 2호점",
            BigDecimal.valueOf(37.497942),
            BigDecimal.valueOf(127.027621),
            "서울시 송파구 위례성대로 10",
            "서울시 송파구 방이동 44-1",
            "02-1234-5678",
            null
        );
        shopLifecycleService.changeCupDepositEnabled(shopId, true);
        shopLifecycleService.updateHolidayClosure(shopId, true, actor);
        shopLifecycleService.changeVisibility(shopId, true, actor);
        shopLifecycleService.closeShop(shopId);

        assertThat(fakeShopPersistence.lockedLoads).isEqualTo(5);
        assertThat(fakeShopPersistence.unlockedLoads).isZero();
    }

    @Test
    @DisplayName("찜하기는 가게 존재만 확인하고 가게를 잠그지 않는다")
    void toggleBookmark_doesNotLockShop() {
        ShopId shopId = createShop(CEO_ID).getShopId();

        assertThat(shopLifecycleService.toggleBookmark(shopId.value(), MemberId.of(1L))).isTrue();

        assertThat(fakeShopPersistence.lockedLoads).isZero();
        assertThat(fakeShopPersistence.unlockedLoads).isEqualTo(1);
    }

    @Test
    @DisplayName("전화번호와 함께 등록하면 양끝 공백을 빼고 저장한 가게의 전화번호 목록에 관리자 주체로 추가한다")
    void createShop_withPhoneNumber_addsToList() {
        Shop shop = createShop(null, " " + PHONE_NUMBER + " ");

        assertThat(fakeShopPersistence.shops.get(shop.getId()).getPhoneNumber()).isNull();
        verify(shopPhoneNumberService)
            .addPhoneNumber(shop.getShopId(), PHONE_NUMBER, false, ShopChangeActor.admin(ADMIN_ID));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("전화번호가 비어 있으면 등록할 때 전화번호 목록을 건드리지 않는다")
    void createShop_withoutPhoneNumber_doesNotTouchList(String phoneNumber) {
        createShop(null, phoneNumber);

        verifyNoInteractions(shopPhoneNumberService);
    }

    @Test
    @DisplayName("수정은 가게를 저장한 뒤에 대표번호를 맞춘다")
    void updateShop_assignsPrimaryNumberAfterSavingShop() {
        ShopId shopId = createShop(null).getShopId();
        AtomicReference<String> savedNameAtAssignment = new AtomicReference<>();
        doAnswer(invocation -> {
            savedNameAtAssignment.set(fakeShopPersistence.shops.get(shopId.value()).getName());
            return null;
        }).when(shopPhoneNumberService).assignPrimaryNumber(any(), any(), any());

        shopLifecycleService.updateShop(
            ADMIN_ID,
            shopId,
            STATION_ID,
            "맛있는 분식 2호점",
            BigDecimal.valueOf(37.497942),
            BigDecimal.valueOf(127.027621),
            "서울시 송파구 위례성대로 10",
            "서울시 송파구 방이동 44-1",
            "02-9999-9999",
            null
        );

        assertThat(savedNameAtAssignment.get()).isEqualTo("맛있는 분식 2호점");
        verify(shopPhoneNumberService)
            .assignPrimaryNumber(eq(shopId), eq("02-9999-9999"), eq(ShopChangeActor.admin(ADMIN_ID)));
    }

    private Shop createShop(Long ceoId) {
        return createShop(ceoId, PHONE_NUMBER);
    }

    private Shop createShop(Long ceoId, String phoneNumber) {
        return shopLifecycleService.createShop(
            ADMIN_ID,
            ceoId,
            STATION_ID,
            "맛있는 분식",
            BigDecimal.valueOf(37.497942),
            BigDecimal.valueOf(127.027621),
            "서울시 송파구 위례성대로 10",
            "서울시 송파구 방이동 44-1",
            phoneNumber,
            null
        );
    }

    private static final class FakeShopPersistence implements ShopLoadPort, ShopSavePort {

        private final Map<Long, Shop> shops = new HashMap<>();
        private final AtomicLong sequence = new AtomicLong();
        private int lockedLoads;
        private int unlockedLoads;

        @Override
        public Optional<Shop> findById(ShopId shopId) {
            unlockedLoads++;
            return Optional.ofNullable(shops.get(shopId.value()));
        }

        @Override
        public Optional<Shop> findByIdForUpdate(ShopId shopId) {
            lockedLoads++;
            return Optional.ofNullable(shops.get(shopId.value()));
        }

        @Override
        public Optional<Shop> findVisibleById(ShopId shopId) {
            return findById(shopId);
        }

        @Override
        public Shop save(Shop shop) {
            Long id = shop.getId() == null ? sequence.incrementAndGet() : shop.getId();
            Shop persisted = Shop.reconstitute(
                id,
                shop.getCeoId(),
                shop.getStationId(),
                shop.getName(),
                shop.getLatitude(),
                shop.getLongitude(),
                shop.getRating(),
                shop.getRoadAddress(),
                shop.getLotAddress(),
                shop.getPhoneNumber(),
                shop.getThumbnailImageFileId(),
                shop.getTrademarkImageFileId(),
                shop.isPermanentlyClosed(),
                shop.isHidden(),
                shop.isClosedOnPublicHolidays(),
                shop.getMinOrderAmount(),
                shop.isScheduledOrderEnabled(),
                false,
                false,
                null,
                null
            );
            shops.put(id, persisted);
            return persisted;
        }
    }

    private static final class FakeShopBookmarkPersistence implements ShopBookmarkLoadPort, ShopBookmarkSavePort {

        @Override
        public boolean existsByShopIdAndMemberId(Long shopId, MemberId memberId) {
            return false;
        }

        @Override
        public void deleteByShopIdAndMemberId(Long shopId, MemberId memberId) {
        }

        @Override
        public ShopBookmark save(ShopBookmark shopBookmark) {
            return shopBookmark;
        }
    }

    private static final class FakeShopImageChangeRequestPersistence
        implements ShopImageChangeRequestLoadPort, ShopImageChangeRequestSavePort {

        @Override
        public Optional<ShopImageChangeRequest> findById(Long id) {
            return Optional.empty();
        }

        @Override
        public Optional<ShopImageChangeRequest> findByIdForUpdate(Long id) {
            return Optional.empty();
        }

        @Override
        public boolean existsByShopIdAndImageTypeAndStatus(
            Long shopId,
            com.tastyhouse.domain.shop.model.ShopImageType imageType,
            ApprovalStatus status
        ) {
            return false;
        }

        @Override
        public boolean existsByShopIdAndStatus(Long shopId, ApprovalStatus status) {
            return false;
        }

        @Override
        public ShopImageChangeRequest save(ShopImageChangeRequest shopImageChangeRequest) {
            return shopImageChangeRequest;
        }
    }

    private static final class FakeProhibitedWordLoadPort implements ProhibitedWordLoadPort {

        @Override
        public java.util.List<ProhibitedWord> findAll() {
            return java.util.List.of();
        }
    }
}
