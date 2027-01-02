package com.tastyhouse.webapi.member.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(description = "휴대폰번호 가입 가능 여부 확인 요청")
public record PhoneAvailabilityRequest(
    @NotBlank(message = "휴대폰번호를 입력해주세요.")
    @Pattern(regexp = "^01[0-9]{8,9}$", message = "올바른 휴대폰번호 형식이 아닙니다.")
    @Schema(description = "확인할 휴대폰번호 (숫자만, 01로 시작하는 10~11자리)", example = "01099841511", requiredMode = Schema.RequiredMode.REQUIRED)
    String phoneNumber
) {
}
