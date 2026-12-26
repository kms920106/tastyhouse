package com.tastyhouse.application.shop.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.file.vo.UploadedFileId;
import com.tastyhouse.domain.shared.model.ApprovalStatus;
import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.model.ShopMenuCollectionImage;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.domain.shop.vo.ShopMenuCollectionImageId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopMenuCollectionImageLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopMenuCollectionImageSavePort;
import com.tastyhouse.application.shop.port.out.write.ShopSavePort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShopMenuCollectionImageServiceTest {

    private static final ShopId SHOP_ID = ShopId.of(1L);
    private static final ShopId OTHER_SHOP_ID = ShopId.of(2L);

    @Test
    @DisplayName("등록하면 PENDING 행이 맨 뒤(sort = 현재 개수)에 붙고 손님에게는 아직 노출되지 않는다")
    void registerAppendsPendingImageAtTheEnd() {
        Fixture fixture = fixture(approved(10L, 0), approved(11L, 1));

        Long imageId = fixture.service.register(SHOP_ID, UploadedFileId.of(700L));

        ShopMenuCollectionImage registered = fixture.imagePersistence.require(imageId);
        assertThat(registered.getStatus()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(registered.getSort()).isEqualTo(2);
        assertThat(registered.getImageFileId()).isEqualTo(UploadedFileId.of(700L));
    }

    @Test
    @DisplayName("첫 등록은 sort 0을 받는다 — 빈 가게에서도 순서 부여가 성립한다")
    void firstRegistrationGetsSortZero() {
        Fixture fixture = fixture();

        Long imageId = fixture.service.register(SHOP_ID, UploadedFileId.of(700L));

        assertThat(fixture.imagePersistence.require(imageId).getSort()).isZero();
    }

    @Test
    @DisplayName("없는 가게에 등록하면 SHOP_NOT_FOUND — 유령 가게에 이미지가 붙지 않는다")
    void registerOnMissingShopIsRejected() {
        Fixture fixture = fixture();

        assertThatThrownBy(() -> fixture.service.register(ShopId.of(99L), UploadedFileId.of(700L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("errorCode", ApplicationErrorCode.SHOP_NOT_FOUND);
    }

    @Test
    @DisplayName("6개가 차 있으면 7번째 등록은 SHOP_MENU_COLLECTION_IMAGE_LIMIT_EXCEEDED로 거부된다")
    void registerBeyondSixIsRejected() {
        Fixture fixture = fixture(
            approved(10L, 0), approved(11L, 1), approved(12L, 2),
            approved(13L, 3), approved(14L, 4), approved(15L, 5)
        );

        assertThatThrownBy(() -> fixture.service.register(SHOP_ID, UploadedFileId.of(700L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("errorCode", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("정원은 상태를 가리지 않는다 — 승인 1 + 대기 3 + 반려 2로도 6개가 차 등록이 거부된다")
    void pendingAndRejectedImagesOccupySlots() {
        Fixture fixture = fixture(
            approved(10L, 0),
            pending(11L, 1), pending(12L, 2), pending(13L, 3),
            rejected(14L, 4), rejected(15L, 5)
        );

        assertThatThrownBy(() -> fixture.service.register(SHOP_ID, UploadedFileId.of(700L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("errorCode", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("정확히 5개까지는 통과한다 — 상한이 6개로 열려 있다(off-by-one 방지)")
    void registerAtFiveSucceeds() {
        Fixture fixture = fixture(
            approved(10L, 0), pending(11L, 1), rejected(12L, 2),
            approved(13L, 3), pending(14L, 4)
        );

        Long imageId = fixture.service.register(SHOP_ID, UploadedFileId.of(700L));

        assertThat(fixture.imagePersistence.require(imageId).getSort()).isEqualTo(5);
    }

    @Test
    @DisplayName("승인 1 + 반려 1에서 승인분 삭제는 거부된다 — 전체 건수로 세면 통과해 손님 화면이 빈다")
    void deletingTheOnlyApprovedImageIsRejectedEvenWhenARejectedRowExists() {
        Fixture fixture = fixture(approved(10L, 0), rejected(11L, 1));

        assertThatThrownBy(() -> fixture.service.delete(SHOP_ID, ShopMenuCollectionImageId.of(10L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue(
                "errorCode", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_LAST_CANNOT_DELETE);
        assertThat(fixture.imagePersistence.idsOf(SHOP_ID)).containsExactly(10L, 11L);
    }

    @Test
    @DisplayName("승인 1 + 반려 1에서 반려분 삭제는 통과한다 — 노출 건수가 줄지 않는다")
    void deletingARejectedImageSucceedsWhileOneApprovedRemains() {
        Fixture fixture = fixture(approved(10L, 0), rejected(11L, 1));

        fixture.service.delete(SHOP_ID, ShopMenuCollectionImageId.of(11L));

        assertThat(fixture.imagePersistence.idsOf(SHOP_ID)).containsExactly(10L);
    }

    @Test
    @DisplayName("대기분 삭제도 통과한다 — 대기 중인 것은 아직 노출되지 않아 하한을 지탱하지 않는다")
    void deletingAPendingImageSucceedsWhileOneApprovedRemains() {
        Fixture fixture = fixture(approved(10L, 0), pending(11L, 1));

        fixture.service.delete(SHOP_ID, ShopMenuCollectionImageId.of(11L));

        assertThat(fixture.imagePersistence.idsOf(SHOP_ID)).containsExactly(10L);
    }

    @Test
    @DisplayName("승인 2개 중 하나를 지우는 것은 통과한다 — 승인분이 1개 남는다")
    void deletingOneOfTwoApprovedImagesSucceeds() {
        Fixture fixture = fixture(approved(10L, 0), approved(11L, 1));

        fixture.service.delete(SHOP_ID, ShopMenuCollectionImageId.of(10L));

        assertThat(fixture.imagePersistence.idsOf(SHOP_ID)).containsExactly(11L);
    }

    @Test
    @DisplayName("승인분이 하나뿐이면 그것을 지우려는 요청은 거부된다 — 0개가 되면 첫 화면이 빈다")
    void deletingTheLastApprovedImageIsRejected() {
        Fixture fixture = fixture(approved(10L, 0));

        assertThatThrownBy(() -> fixture.service.delete(SHOP_ID, ShopMenuCollectionImageId.of(10L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue(
                "errorCode", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_LAST_CANNOT_DELETE);
    }

    @Test
    @DisplayName("삭제 후 남은 것의 sort가 0..N-1로 다시 매겨진다 — 구멍이 남으면 다음 등록이 쓰인 순서를 받는다")
    void deleteRenumbersRemainingSortWithoutGaps() {
        Fixture fixture = fixture(approved(10L, 0), approved(11L, 1), pending(12L, 2), approved(13L, 3));

        fixture.service.delete(SHOP_ID, ShopMenuCollectionImageId.of(11L));

        assertThat(fixture.imagePersistence.sortsOf())
            .containsExactly(entry(10L, 0), entry(12L, 1), entry(13L, 2));
        assertThat(fixture.imagePersistence.lockedIds).containsExactly(10L, 11L, 12L, 13L);
    }

    @Test
    @DisplayName("남의 가게 이미지 삭제는 SHOP_MENU_COLLECTION_IMAGE_NOT_FOUND로 합쳐 존재를 숨긴다")
    void deletingAnotherShopsImageIsNotFound() {
        Fixture fixture = fixture(approved(10L, 0), approved(11L, 1));
        fixture.imagePersistence.put(otherShopApproved());

        assertThatThrownBy(() -> fixture.service.delete(SHOP_ID, ShopMenuCollectionImageId.of(20L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("errorCode", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_NOT_FOUND);
        assertThat(fixture.imagePersistence.idsOf(OTHER_SHOP_ID)).containsExactly(20L);
    }

    @Test
    @DisplayName("전체 목록을 순서만 바꿔 보내면 sort가 보낸 순서대로 0..N-1로 다시 매겨진다")
    void reorderRenumbersToRequestedOrder() {
        Fixture fixture = fixture(approved(10L, 0), approved(11L, 1), approved(12L, 2));

        fixture.service.reorder(SHOP_ID, List.of(12L, 10L, 11L));

        assertThat(fixture.imagePersistence.sortsOf())
            .containsExactly(entry(12L, 0), entry(10L, 1), entry(11L, 2));
        assertThat(fixture.imagePersistence.lockedIds).containsExactly(10L, 11L, 12L);
    }

    @Test
    @DisplayName("순서를 바꿔도 status는 그대로다 — 배치는 검수 대상이 아니므로 대기 이미지가 노출되지 않는다")
    void reorderNeverChangesStatus() {
        Fixture fixture = fixture(approved(10L, 0), pending(11L, 1), rejected(12L, 2));

        fixture.service.reorder(SHOP_ID, List.of(11L, 12L, 10L));

        assertThat(fixture.imagePersistence.require(10L).getStatus()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(fixture.imagePersistence.require(11L).getStatus()).isEqualTo(ApprovalStatus.PENDING);
        assertThat(fixture.imagePersistence.require(12L).getStatus()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(fixture.imagePersistence.require(12L).getRejectReason()).isEqualTo("사진이 어둡습니다.");
    }

    @Test
    @DisplayName("부분 목록은 ORDER_TARGET_MISMATCH로 거부된다 — 빠진 이미지가 조용히 뒤로 밀리지 않는다")
    void reorderWithSubsetIsRejected() {
        Fixture fixture = fixture(approved(10L, 0), approved(11L, 1), approved(12L, 2));

        assertThatThrownBy(() -> fixture.service.reorder(SHOP_ID, List.of(12L, 10L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue(
                "errorCode", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_ORDER_TARGET_MISMATCH);
        assertThat(fixture.imagePersistence.sortsOf())
            .containsExactly(entry(10L, 0), entry(11L, 1), entry(12L, 2));
    }

    @Test
    @DisplayName("현재 목록에 없는 id가 섞인 초과 목록도 ORDER_TARGET_MISMATCH로 거부된다")
    void reorderWithSupersetIsRejected() {
        Fixture fixture = fixture(approved(10L, 0), approved(11L, 1));

        assertThatThrownBy(() -> fixture.service.reorder(SHOP_ID, List.of(10L, 11L, 99L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue(
                "errorCode", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_ORDER_TARGET_MISMATCH);
    }

    @Test
    @DisplayName("개수는 맞지만 모르는 id가 섞이면 거부된다 — 개수만 세는 검증으로는 통과해버린다")
    void reorderWithUnknownIdOfSameSizeIsRejected() {
        Fixture fixture = fixture(approved(10L, 0), approved(11L, 1));

        assertThatThrownBy(() -> fixture.service.reorder(SHOP_ID, List.of(10L, 99L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue(
                "errorCode", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_ORDER_TARGET_MISMATCH);
        assertThat(fixture.imagePersistence.sortsOf())
            .containsExactly(entry(10L, 0), entry(11L, 1));
    }

    @Test
    @DisplayName("남의 가게 이미지 id로 순서를 바꾸려는 요청도 거부된다 — 남의 행이 내 목록으로 끌려오지 않는다")
    void reorderWithAnotherShopsImageIdIsRejected() {
        Fixture fixture = fixture(approved(10L, 0), approved(11L, 1));
        fixture.imagePersistence.put(otherShopApproved());

        assertThatThrownBy(() -> fixture.service.reorder(SHOP_ID, List.of(10L, 20L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue(
                "errorCode", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_ORDER_TARGET_MISMATCH);
        assertThat(fixture.imagePersistence.require(20L).getSort()).isZero();
    }

    @Test
    @DisplayName("승인하면 APPROVED가 되고 sort는 건드리지 않는다 — 승인만으로 첫 화면 이미지가 바뀌지 않는다")
    void approveFlipsStatusOnly() {
        Fixture fixture = fixture(approved(10L, 0), pending(11L, 1));

        fixture.service.approve(ShopMenuCollectionImageId.of(11L));

        ShopMenuCollectionImage approved = fixture.imagePersistence.require(11L);
        assertThat(approved.getStatus()).isEqualTo(ApprovalStatus.APPROVED);
        assertThat(approved.getRejectReason()).isNull();
        assertThat(approved.getSort()).isEqualTo(1);
        assertThat(fixture.imagePersistence.lockedIds).containsExactly(11L);
    }

    @Test
    @DisplayName("반려하면 REJECTED가 되고 사유가 남는다 — 점주가 무엇을 고쳐 다시 올릴지 알아야 한다")
    void rejectStoresReason() {
        Fixture fixture = fixture(approved(10L, 0), pending(11L, 1));

        fixture.service.reject(ShopMenuCollectionImageId.of(11L), "메뉴판 글씨가 흐립니다.");

        ShopMenuCollectionImage rejected = fixture.imagePersistence.require(11L);
        assertThat(rejected.getStatus()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(rejected.getRejectReason()).isEqualTo("메뉴판 글씨가 흐립니다.");
        assertThat(fixture.imagePersistence.lockedIds).containsExactly(11L);
    }

    @Test
    @DisplayName("이미 승인된 건을 다시 승인하면 NOT_PENDING(409) — 검수는 한 번만 통과한다")
    void approvingAnApprovedImageIsRejected() {
        Fixture fixture = fixture(approved(10L, 0));

        assertThatThrownBy(() -> fixture.service.approve(ShopMenuCollectionImageId.of(10L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("errorCode", DomainErrorCode.SHOP_MENU_COLLECTION_IMAGE_NOT_PENDING);
    }

    @Test
    @DisplayName("이미 반려된 건을 승인하면 NOT_PENDING — 반려분이 재등록 없이 되살아나지 않는다")
    void approvingARejectedImageIsRejected() {
        Fixture fixture = fixture(approved(10L, 0), rejected(11L, 1));

        assertThatThrownBy(() -> fixture.service.approve(ShopMenuCollectionImageId.of(11L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("errorCode", DomainErrorCode.SHOP_MENU_COLLECTION_IMAGE_NOT_PENDING);
        assertThat(fixture.imagePersistence.require(11L).getStatus()).isEqualTo(ApprovalStatus.REJECTED);
    }

    @Test
    @DisplayName("이미 승인된 건을 반려하면 NOT_PENDING — 노출 중인 이미지가 사후 반려로 사라지지 않는다")
    void rejectingAnApprovedImageIsRejected() {
        Fixture fixture = fixture(approved(10L, 0));

        assertThatThrownBy(() ->
            fixture.service.reject(ShopMenuCollectionImageId.of(10L), "다시 보니 흐립니다."))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("errorCode", DomainErrorCode.SHOP_MENU_COLLECTION_IMAGE_NOT_PENDING);
        assertThat(fixture.imagePersistence.require(10L).getRejectReason()).isNull();
    }

    @Test
    @DisplayName("없는 이미지를 검수하면 SHOP_MENU_COLLECTION_IMAGE_NOT_FOUND(404)")
    void reviewingMissingImageIsNotFound() {
        Fixture fixture = fixture(approved(10L, 0));

        assertThatThrownBy(() -> fixture.service.approve(ShopMenuCollectionImageId.of(99L)))
            .isInstanceOf(BusinessException.class)
            .hasFieldOrPropertyWithValue("errorCode", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_NOT_FOUND);
    }

    private static ShopMenuCollectionImage approved(Long id, int sort) {
        return image(id, SHOP_ID, sort, ApprovalStatus.APPROVED, null);
    }

    private static ShopMenuCollectionImage pending(Long id, int sort) {
        return image(id, SHOP_ID, sort, ApprovalStatus.PENDING, null);
    }

    private static ShopMenuCollectionImage rejected(Long id, int sort) {
        return image(id, SHOP_ID, sort, ApprovalStatus.REJECTED, "사진이 어둡습니다.");
    }

    private static ShopMenuCollectionImage otherShopApproved() {
        return image(20L, OTHER_SHOP_ID, 0, ApprovalStatus.APPROVED, null);
    }

    private static ShopMenuCollectionImage image(
        Long id,
        ShopId shopId,
        int sort,
        ApprovalStatus status,
        String rejectReason
    ) {
        return ShopMenuCollectionImage.reconstitute(
            id, shopId, UploadedFileId.of(500L + id), sort, status, rejectReason, null, null
        );
    }

    private static Map.Entry<Long, Integer> entry(Long imageId, int sort) {
        return Map.entry(imageId, sort);
    }

    private static Fixture fixture(ShopMenuCollectionImage... images) {
        FakeShopMenuCollectionImagePersistence imagePersistence =
            new FakeShopMenuCollectionImagePersistence(List.of(images));
        return new Fixture(
            new ShopMenuCollectionImageService(imagePersistence, imagePersistence, new FakeShopPersistence()),
            imagePersistence
        );
    }

    private record Fixture(
        ShopMenuCollectionImageService service,
        FakeShopMenuCollectionImagePersistence imagePersistence
    ) {
    }

    private static final class FakeShopMenuCollectionImagePersistence
        implements ShopMenuCollectionImageLoadPort, ShopMenuCollectionImageSavePort {

        private final Map<Long, ShopMenuCollectionImage> images = new LinkedHashMap<>();
        private final List<Long> lockedIds = new ArrayList<>();
        private long sequence = 900L;

        private FakeShopMenuCollectionImagePersistence(List<ShopMenuCollectionImage> images) {
            images.forEach(this::put);
        }

        void put(ShopMenuCollectionImage image) {
            this.images.put(image.getId(), image);
        }

        ShopMenuCollectionImage require(Long id) {
            ShopMenuCollectionImage image = images.get(id);
            if (image == null) {
                throw new AssertionError("저장되지 않은 메뉴모음컷: " + id);
            }
            return image;
        }

        List<Long> idsOf(ShopId shopId) {
            return imagesOf(shopId).stream().map(ShopMenuCollectionImage::getId).toList();
        }

        List<Map.Entry<Long, Integer>> sortsOf() {
            return imagesOf(SHOP_ID).stream()
                .map(image -> Map.entry(image.getId(), image.getSort()))
                .toList();
        }

        private List<ShopMenuCollectionImage> imagesOf(ShopId shopId) {
            List<ShopMenuCollectionImage> found = new ArrayList<>();
            for (ShopMenuCollectionImage image : images.values()) {
                if (image.getShopId().equals(shopId)) {
                    found.add(image);
                }
            }
            found.sort(Comparator.comparingInt(ShopMenuCollectionImage::getSort));
            return found;
        }

        @Override
        public ShopMenuCollectionImage save(ShopMenuCollectionImage image) {
            if (image.getId() != null) {
                images.put(image.getId(), image);
                return image;
            }
            ShopMenuCollectionImage persisted = ShopMenuCollectionImage.reconstitute(
                ++sequence,
                image.getShopId(),
                image.getImageFileId(),
                image.getSort(),
                image.getStatus(),
                image.getRejectReason(),
                null,
                null
            );
            images.put(persisted.getId(), persisted);
            return persisted;
        }

        @Override
        public Optional<ShopMenuCollectionImage> findById(ShopMenuCollectionImageId id) {
            return Optional.ofNullable(images.get(id.value()));
        }

        @Override
        public Optional<ShopMenuCollectionImage> findByIdForUpdate(ShopMenuCollectionImageId id) {
            lockedIds.add(id.value());
            return findById(id);
        }

        @Override
        public List<ShopMenuCollectionImage> findAllByShopId(ShopId shopId) {
            return imagesOf(shopId);
        }

        @Override
        public List<ShopMenuCollectionImage> findAllByShopIdForUpdate(ShopId shopId) {
            List<ShopMenuCollectionImage> found = imagesOf(shopId);
            found.forEach(image -> lockedIds.add(image.getId()));
            return found;
        }

        @Override
        public void delete(ShopMenuCollectionImage image) {
            images.remove(image.getId());
        }
    }

    private static final class FakeShopPersistence implements ShopLoadPort, ShopSavePort {

        private final Map<Long, Shop> shops = new LinkedHashMap<>();

        private FakeShopPersistence() {
            shops.put(SHOP_ID.value(), shop(SHOP_ID));
            shops.put(OTHER_SHOP_ID.value(), shop(OTHER_SHOP_ID));
        }

        private static Shop shop(ShopId shopId) {
            return Shop.reconstitute(
                shopId.value(), null, null, "맛있는 분식 " + shopId.value(),
                BigDecimal.valueOf(37.497942), BigDecimal.valueOf(127.027621), 4.5,
                "서울시 송파구 위례성대로 10", "서울시 송파구 방이동 44-1", "02-1234-5678",
                null, null, false, false, false, 10000, false, false, false, null, null
            );
        }

        @Override
        public Optional<Shop> findById(ShopId shopId) {
            return Optional.ofNullable(shops.get(shopId.value()));
        }

        @Override
        public Optional<Shop> findByIdForUpdate(ShopId shopId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Shop> findVisibleById(ShopId shopId) {
            return findById(shopId);
        }

        @Override
        public Shop save(Shop shop) {
            throw new UnsupportedOperationException();
        }
    }
}
