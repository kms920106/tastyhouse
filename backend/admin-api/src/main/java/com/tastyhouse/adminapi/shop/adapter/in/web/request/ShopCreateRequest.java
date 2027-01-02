package com.tastyhouse.adminapi.shop.adapter.in.web.request;

import java.math.BigDecimal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import com.tastyhouse.application.shop.port.in.ShopCreateCommand;

@Schema(description = "가게 등록 요청")
public record ShopCreateRequest(
    @Positive(message = "점주 ID는 양수여야 합니다.")
    @Schema(description = "소유 점주 ID (미지정 시 점주 미배정 가게)", example = "1")
    Long ceoId,

    @NotNull(message = "지하철역 ID는 필수입니다.")
    @Positive(message = "지하철역 ID는 양수여야 합니다.")
    @Schema(description = "지하철역 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    Long stationId,

    @NotBlank(message = "상호명은 필수입니다.")
    @Size(max = 255, message = "상호명은 255자를 초과할 수 없습니다.")
    @Schema(description = "상호명", example = "맛있는 분식", requiredMode = Schema.RequiredMode.REQUIRED)
    String name,

    @NotNull(message = "위도는 필수입니다.")
    @Schema(description = "위도", example = "37.123456", requiredMode = Schema.RequiredMode.REQUIRED)
    BigDecimal latitude,

    @NotNull(message = "경도는 필수입니다.")
    @Schema(description = "경도", example = "127.123456", requiredMode = Schema.RequiredMode.REQUIRED)
    BigDecimal longitude,

    @Size(max = 500, message = "도로명 주소는 500자를 초과할 수 없습니다.")
    @Schema(description = "도로명 주소", example = "서울시 강남구 테헤란로 1")
    String roadAddress,

    @Size(max = 500, message = "지번 주소는 500자를 초과할 수 없습니다.")
    @Schema(description = "지번 주소", example = "서울시 강남구 역삼동 1-1")
    String lotAddress,

    @Size(max = 20, message = "전화번호는 20자를 초과할 수 없습니다.")
    @Schema(description = "전화번호", example = "02-1234-5678")
    String phoneNumber,

    @Positive(message = "썸네일 이미지 파일 ID는 양수여야 합니다.")
    @Schema(description = "썸네일 이미지 파일 ID", example = "10")
    Long thumbnailImageFileId
) {

    public ShopCreateCommand toCommand(Long adminId) {
        return new ShopCreateCommand(
            adminId, ceoId, stationId, name, latitude, longitude,
            roadAddress, lotAddress, phoneNumber, thumbnailImageFileId
        );
    }
}
