package com.tastyhouse.application.shop.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.region.model.AdminDong;
import com.tastyhouse.domain.region.vo.AdminDongId;
import com.tastyhouse.domain.shared.geo.GeoBoundingBox;
import com.tastyhouse.domain.shop.model.DeliveryAreaSource;
import com.tastyhouse.domain.shop.model.ShopChangeActionType;
import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.model.ShopChangeHistory;
import com.tastyhouse.domain.shop.model.ShopChangeType;
import com.tastyhouse.domain.shop.model.ShopDeliveryArea;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.region.port.out.write.AdminDongLoadPort;
import com.tastyhouse.application.region.port.out.write.AdminDongSavePort;
import com.tastyhouse.application.region.port.out.write.AdminDongSyncResult;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.CeoErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.out.write.ShopDeliveryAreaLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopDeliveryAreaSavePort;
import com.tastyhouse.application.shop.port.out.write.ShopDeliveryTipRegionLoadPort;
import com.tastyhouse.testsupport.shop.service.RecordingShopChangeHistorySavePort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShopDeliveryAreaServiceTest {

    private static final ShopId SHOP_ID = ShopId.of(1L);
    private static final AdminDongId ADMIN_DONG_ID = AdminDongId.of(100L);
    private static final ShopChangeActor ACTOR = ShopChangeActor.ceo(9L);

    @Nested
    @DisplayName("addArea")
    class AddArea {

        @Test
        @DisplayName("행정동이 마스터에 없으면 ADMIN_DONG_NOT_FOUND로 거부한다")
        void addArea_rejectsUnknownAdminDong() {
            ShopDeliveryAreaService service = service(new AdminDongPersistenceFake(), new ShopDeliveryAreaPersistenceFake(), new ShopDeliveryTipRegionLoadPortFake());

            assertThatThrownBy(() -> service.addArea(SHOP_ID, ADMIN_DONG_ID, ACTOR))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(CeoErrorCode.ADMIN_DONG_NOT_FOUND);
        }

        @Test
        @DisplayName("같은 가게에 같은 행정동을 다시 등록하면 SHOP_DELIVERY_AREA_DUPLICATED로 거부한다")
        void addArea_rejectsDuplicate() {
            ShopDeliveryAreaPersistenceFake areaPersistence = new ShopDeliveryAreaPersistenceFake();
            areaPersistence.save(ShopDeliveryArea.of(SHOP_ID, ADMIN_DONG_ID));
            ShopDeliveryAreaService service = service(adminDongRepositoryWith(ADMIN_DONG_ID), areaPersistence, new ShopDeliveryTipRegionLoadPortFake());

            assertThatThrownBy(() -> service.addArea(SHOP_ID, ADMIN_DONG_ID, ACTOR))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(CeoErrorCode.SHOP_DELIVERY_AREA_DUPLICATED);
        }

        @Test
        @DisplayName("행정동이 실재하고 중복이 아니면 저장 후 생성된 식별자를 반환한다")
        void addArea_savesAndReturnsId() {
            ShopDeliveryAreaPersistenceFake areaPersistence = new ShopDeliveryAreaPersistenceFake();
            ShopDeliveryAreaService service = service(adminDongRepositoryWith(ADMIN_DONG_ID), areaPersistence, new ShopDeliveryTipRegionLoadPortFake());

            Long deliveryAreaId = service.addArea(SHOP_ID, ADMIN_DONG_ID, ACTOR);

            assertThat(deliveryAreaId).isNotNull();
            assertThat(areaPersistence.findByShopId(SHOP_ID)).hasSize(1);
            assertThat(areaPersistence.findById(deliveryAreaId)).isPresent();
            assertThat(areaPersistence.findById(deliveryAreaId).orElseThrow().getAdminDongId()).isEqualTo(ADMIN_DONG_ID);
        }
    }

    @Nested
    @DisplayName("removeArea")
    class RemoveArea {

        @Test
        @DisplayName("존재하지 않는 배달가능지역은 SHOP_DELIVERY_AREA_NOT_FOUND로 거부한다")
        void removeArea_rejectsMissingArea() {
            ShopDeliveryAreaService service = service(adminDongRepositoryWith(ADMIN_DONG_ID), new ShopDeliveryAreaPersistenceFake(), new ShopDeliveryTipRegionLoadPortFake());

            assertThatThrownBy(() -> service.removeArea(999L, ACTOR))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(ApplicationErrorCode.SHOP_DELIVERY_AREA_NOT_FOUND);
        }

        @Test
        @DisplayName("그 행정동을 참조하는 지역별 배달팁이 있으면 SHOP_DELIVERY_AREA_IN_USE로 삭제를 차단한다")
        void removeArea_rejectsWhenReferencedByRegionTip() {
            ShopDeliveryAreaPersistenceFake areaPersistence = new ShopDeliveryAreaPersistenceFake();
            Long deliveryAreaId = areaPersistence.save(ShopDeliveryArea.of(SHOP_ID, ADMIN_DONG_ID)).getId();
            ShopDeliveryTipRegionLoadPortFake regionLoadPort = new ShopDeliveryTipRegionLoadPortFake();
            regionLoadPort.addRegionTipOnAdminDong(SHOP_ID);
            ShopDeliveryAreaService service = service(adminDongRepositoryWith(ADMIN_DONG_ID), areaPersistence, regionLoadPort);

            assertThatThrownBy(() -> service.removeArea(deliveryAreaId, ACTOR))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).getErrorCode())
                .isEqualTo(CeoErrorCode.SHOP_DELIVERY_AREA_IN_USE);
            assertThat(areaPersistence.findById(deliveryAreaId)).isPresent();
        }

        @Test
        @DisplayName("다른 가게가 같은 행정동에 지역별 배달팁을 뒀어도 내 배달가능지역 삭제는 막지 않는다")
        void removeArea_ignoresOtherShopRegionTip() {
            ShopDeliveryAreaPersistenceFake areaPersistence = new ShopDeliveryAreaPersistenceFake();
            Long deliveryAreaId = areaPersistence.save(ShopDeliveryArea.of(SHOP_ID, ADMIN_DONG_ID)).getId();
            ShopDeliveryTipRegionLoadPortFake regionLoadPort = new ShopDeliveryTipRegionLoadPortFake();
            regionLoadPort.addRegionTipOnAdminDong(ShopId.of(2L));
            ShopDeliveryAreaService service = service(adminDongRepositoryWith(ADMIN_DONG_ID), areaPersistence, regionLoadPort);

            service.removeArea(deliveryAreaId, ACTOR);

            assertThat(areaPersistence.findById(deliveryAreaId)).isEmpty();
        }

        @Test
        @DisplayName("참조하는 지역별 배달팁이 없으면 삭제한다")
        void removeArea_deletesWhenNotReferenced() {
            ShopDeliveryAreaPersistenceFake areaPersistence = new ShopDeliveryAreaPersistenceFake();
            Long deliveryAreaId = areaPersistence.save(ShopDeliveryArea.of(SHOP_ID, ADMIN_DONG_ID)).getId();
            ShopDeliveryAreaService service = service(adminDongRepositoryWith(ADMIN_DONG_ID), areaPersistence, new ShopDeliveryTipRegionLoadPortFake());

            service.removeArea(deliveryAreaId, ACTOR);

            assertThat(areaPersistence.findByShopId(SHOP_ID)).isEmpty();
        }
    }

    @Nested
    @DisplayName("변경이력")
    class ChangeHistory {

        @Test
        @DisplayName("단건 등록·삭제는 행정동 이름으로 CREATE·DELETE 한 행씩 남긴다")
        void addAndRemoveArea_recordRowLevelHistory() {
            RecordingShopChangeHistorySavePort historySavePort = new RecordingShopChangeHistorySavePort();
            ShopDeliveryAreaPersistenceFake areaPersistence = new ShopDeliveryAreaPersistenceFake();
            ShopDeliveryAreaService service = new ShopDeliveryAreaService(
                areaPersistence,
                areaPersistence,
                adminDongRepositoryWith(ADMIN_DONG_ID),
                new ShopDeliveryTipRegionLoadPortFake(),
                new ShopChangeHistoryRecorder(historySavePort)
            );

            Long deliveryAreaId = service.addArea(SHOP_ID, ADMIN_DONG_ID, ACTOR);
            service.removeArea(deliveryAreaId, ACTOR);

            List<ShopChangeHistory> histories = historySavePort.savedOf(ShopChangeType.DELIVERY_AREA);
            assertThat(histories).hasSize(2);
            assertThat(histories.getFirst().getActionType()).isEqualTo(ShopChangeActionType.CREATE);
            assertThat(histories.getFirst().getPreviousValue()).isNull();
            assertThat(histories.getFirst().getNewValue()).isEqualTo("서울특별시 강남구 역삼1동");
            assertThat(histories.get(1).getActionType()).isEqualTo(ShopChangeActionType.DELETE);
            assertThat(histories.get(1).getPreviousValue()).isEqualTo("서울특별시 강남구 역삼1동");
            assertThat(histories.get(1).getNewValue()).isNull();
        }

        @Test
        @DisplayName("일괄 추가는 추가된 동 수와 무관하게 이력 1행만 남기고 전체 스냅샷을 담는다")
        void addAreas_recordsSingleSnapshotRow() {
            RecordingShopChangeHistorySavePort historySavePort = new RecordingShopChangeHistorySavePort();
            AdminDongId second = AdminDongId.of(200L);
            ShopDeliveryAreaPersistenceFake shopDeliveryAreaPersistenceFake = new ShopDeliveryAreaPersistenceFake();
            ShopDeliveryAreaService service = new ShopDeliveryAreaService(
                shopDeliveryAreaPersistenceFake,
                shopDeliveryAreaPersistenceFake,
                adminDongRepositoryWith(ADMIN_DONG_ID, second),
                new ShopDeliveryTipRegionLoadPortFake(),
                new ShopChangeHistoryRecorder(historySavePort)
            );

            service.addAreas(SHOP_ID, List.of(ADMIN_DONG_ID, second), ACTOR);

            List<ShopChangeHistory> histories = historySavePort.savedOf(ShopChangeType.DELIVERY_AREA);
            assertThat(histories).hasSize(1);
            assertThat(histories.getFirst().getActionType()).isEqualTo(ShopChangeActionType.UPDATE);
            assertThat(histories.getFirst().getPreviousValue()).isEqualTo("없음");

            assertThat(histories.getFirst().getNewValue().lines()).hasSize(2);
        }
    }

    private static ShopDeliveryAreaService service(
        AdminDongLoadPort adminDongLoadPort,
        ShopDeliveryAreaPersistenceFake shopDeliveryAreaPersistence,
        ShopDeliveryTipRegionLoadPort shopDeliveryTipRegionLoadPort
    ) {
        return new ShopDeliveryAreaService(
            shopDeliveryAreaPersistence,
            shopDeliveryAreaPersistence,
            adminDongLoadPort,
            shopDeliveryTipRegionLoadPort,
            new ShopChangeHistoryRecorder(new RecordingShopChangeHistorySavePort())
        );
    }

    private static AdminDongPersistenceFake adminDongRepositoryWith(AdminDongId... adminDongIds) {
        AdminDongPersistenceFake fake = new AdminDongPersistenceFake();
        for (AdminDongId adminDongId : adminDongIds) {
            fake.add(adminDongId);
        }
        return fake;
    }

    private static final class AdminDongPersistenceFake implements AdminDongLoadPort, AdminDongSavePort {

        @Override
        public AdminDongSyncResult synchronize(List<AdminDong> adminDongs) {
            throw new UnsupportedOperationException("동기화는 이 테스트의 대상이 아닙니다.");
        }

        private final Map<Long, AdminDong> adminDongs = new LinkedHashMap<>();

        void add(AdminDongId adminDongId) {
            adminDongs.put(
                adminDongId.value(),
                AdminDong.reconstitute(adminDongId.value(), "1168053100", "서울특별시", "강남구", "역삼1동", true, null, List.of())
            );
        }

        @Override
        public Optional<AdminDong> findById(AdminDongId adminDongId) {
            return Optional.ofNullable(adminDongs.get(adminDongId.value()));
        }

        @Override
        public boolean existsActiveById(AdminDongId adminDongId) {
            return adminDongs.containsKey(adminDongId.value());
        }

        @Override
        public List<AdminDong> findAllActiveWithinBoundingBox(GeoBoundingBox boundingBox) {
            return adminDongs.values().stream()
                .filter(AdminDong::hasCenter)
                .filter(adminDong -> boundingBox.contains(adminDong.getCenter()))
                .toList();
        }

        @Override
        public List<AdminDong> findAllActiveByIds(Collection<AdminDongId> adminDongIds) {
            return adminDongIds.stream()
                .map(adminDongId -> adminDongs.get(adminDongId.value()))
                .filter(java.util.Objects::nonNull)
                .toList();
        }

        @Override
        public Set<AdminDongId> filterActiveIds(Collection<AdminDongId> adminDongIds) {
            return adminDongIds.stream()
                .filter(adminDongId -> adminDongs.containsKey(adminDongId.value()))
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        }

        @Override
        public Optional<AdminDong> findActiveByDongNameMatch(String sidoName, String sigunguName, String dongName) {
            return adminDongs.values().stream()
                .filter(adminDong -> adminDong.getSidoName().equals(sidoName)
                    && adminDong.getSigunguName().equals(sigunguName)
                    && adminDong.getDongName().equals(dongName))
                .findFirst();
        }
    }

    private static final class ShopDeliveryAreaPersistenceFake implements ShopDeliveryAreaLoadPort, ShopDeliveryAreaSavePort {

        private final Map<Long, ShopDeliveryArea> areas = new LinkedHashMap<>();
        private long sequence = 0L;

        @Override
        public List<ShopDeliveryArea> findByShopId(ShopId shopId) {
            return areas.values().stream()
                .filter(area -> area.getShopId().equals(shopId))
                .toList();
        }

        @Override
        public Optional<ShopDeliveryArea> findById(Long deliveryAreaId) {
            return Optional.ofNullable(areas.get(deliveryAreaId));
        }

        @Override
        public boolean existsByShopIdAndAdminDongId(ShopId shopId, AdminDongId adminDongId) {
            return areas.values().stream()
                .anyMatch(area -> area.getShopId().equals(shopId) && area.getAdminDongId().equals(adminDongId));
        }

        @Override
        public long countByShopId(ShopId shopId) {
            return findByShopId(shopId).size();
        }

        @Override
        public ShopDeliveryArea save(ShopDeliveryArea shopDeliveryArea) {
            long id = ++sequence;
            ShopDeliveryArea saved = ShopDeliveryArea.reconstitute(id, shopDeliveryArea.getShopId(), shopDeliveryArea.getAdminDongId(), shopDeliveryArea.getSource());
            areas.put(id, saved);
            return saved;
        }

        @Override
        public List<ShopDeliveryArea> saveAll(List<ShopDeliveryArea> shopDeliveryAreas) {
            return shopDeliveryAreas.stream().map(this::save).toList();
        }

        @Override
        public List<ShopDeliveryArea> findByShopIdAndSource(ShopId shopId, DeliveryAreaSource source) {
            return findByShopId(shopId).stream()
                .filter(area -> area.getSource() == source)
                .toList();
        }

        @Override
        public void deleteByShopIdAndSource(ShopId shopId, DeliveryAreaSource source) {
            findByShopIdAndSource(shopId, source).forEach(area -> areas.remove(area.getId()));
        }

        @Override
        public Set<AdminDongId> findAdminDongIdsByShopId(ShopId shopId) {
            return findByShopId(shopId).stream()
                .map(ShopDeliveryArea::getAdminDongId)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
        }

        @Override
        public void deleteById(Long deliveryAreaId) {
            areas.remove(deliveryAreaId);
        }
    }

    private static final class ShopDeliveryTipRegionLoadPortFake implements ShopDeliveryTipRegionLoadPort {

        private final List<String> regionTipKeys = new ArrayList<>();

        void addRegionTipOnAdminDong(ShopId shopId) {
            regionTipKeys.add(key(shopId, ADMIN_DONG_ID));
        }

        @Override
        public boolean existsRegionTipByShopIdAndAdminDongId(ShopId shopId, AdminDongId adminDongId) {
            return regionTipKeys.contains(key(shopId, adminDongId));
        }

        @Override
        public Set<AdminDongId> findRegionTipAdminDongIds(ShopId shopId) {
            Set<AdminDongId> referenced = new LinkedHashSet<>();
            for (String regionTipKey : regionTipKeys) {
                String[] parts = regionTipKey.split(":");
                if (Long.parseLong(parts[0]) == shopId.value()) {
                    referenced.add(AdminDongId.of(Long.parseLong(parts[1])));
                }
            }
            return referenced;
        }

        private static String key(ShopId shopId, AdminDongId adminDongId) {
            return shopId.value() + ":" + adminDongId.value();
        }
    }
}
