package com.tastyhouse.adminapi.shop.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import com.tastyhouse.application.shop.port.in.ShopPhotoCategoryCreateCommand;
import com.tastyhouse.application.shop.port.in.ShopPhotoCategoryUpdateCommand;

@Schema(description = "가게 포토 카테고리 등록/수정 요청")
public record ShopPhotoCategorySaveRequest(
    @NotBlank(message = "카테고리명은 필수입니다.")
    @Size(max = 100, message = "카테고리명은 100자를 초과할 수 없습니다.")
    @Schema(description = "포토 카테고리명", example = "가게 외관", requiredMode = Schema.RequiredMode.REQUIRED)
    String name
) {

    public ShopPhotoCategoryCreateCommand toCreateCommand(Long shopId) {
        return new ShopPhotoCategoryCreateCommand(shopId, name);
    }

    public ShopPhotoCategoryUpdateCommand toUpdateCommand(Long categoryId) {
        return new ShopPhotoCategoryUpdateCommand(categoryId, name);
    }
}
