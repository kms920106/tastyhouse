package com.tastyhouse.ceoapi.shop.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.multipart.MultipartFile;

import com.tastyhouse.application.shop.port.in.ShopContentBoardCreateCommand;

@Schema(description = "가게 콘텐츠보드 등록 요청 (IMAGE/GIF는 file, VIDEO는 youtubeUrl 사용)")
public record ShopContentBoardCreateRequest(
    @NotBlank(message = "콘텐츠 형태는 필수입니다.")
    @Schema(description = "콘텐츠 형태", example = "IMAGE", allowableValues = {"IMAGE", "GIF", "VIDEO"},
        requiredMode = Schema.RequiredMode.REQUIRED)
    String contentType,

    @NotBlank(message = "콘텐츠 주제는 필수입니다.")
    @Schema(description = "콘텐츠 주제", example = "EXTERIOR", allowableValues = {"EXTERIOR", "INTERIOR", "FOOD_STORY", "NEWS"},
        requiredMode = Schema.RequiredMode.REQUIRED)
    String topic,

    @Schema(description = "이미지/GIF 파일 (contentType이 IMAGE 또는 GIF인 경우 필수)")
    MultipartFile file,

    @Size(max = 500, message = "유튜브 영상 URL은 500자를 초과할 수 없습니다.")
    @Schema(description = "유튜브 영상 URL (contentType이 VIDEO인 경우 필수)", example = "https://www.youtube.com/watch?v=abcdefg")
    String youtubeUrl,

    @Schema(description = "설명 (최대 50자)", example = "매장 외부 전경입니다.")
    String description
) {

    public ShopContentBoardCreateCommand toCommand(Long ceoId, Long shopId) {
        return new ShopContentBoardCreateCommand(ceoId, shopId, contentType(), topic(), youtubeUrl(), description());
    }
}
