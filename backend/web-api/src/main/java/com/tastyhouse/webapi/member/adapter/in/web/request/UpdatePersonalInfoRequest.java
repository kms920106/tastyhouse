package com.tastyhouse.webapi.member.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.tastyhouse.application.member.port.in.MemberPersonalInfoUpdateCommand;

@Schema(description = "개인정보 수정 요청")
public record UpdatePersonalInfoRequest(
    @NotNull(message = "이름은 필수입니다.")
    @Size(max = 100, message = "이름은 최대 100자까지 입력 가능합니다.")
    @Schema(description = "이름", example = "홍길동", requiredMode = Schema.RequiredMode.REQUIRED)
    String fullName,

    @Pattern(regexp = "^01[0-9]{8,9}$", message = "올바른 휴대폰번호 형식이 아닙니다.")
    @Schema(description = "휴대폰번호 (숫자만, 01로 시작하는 10~11자리)", example = "01012345678")
    String phoneNumber,

    @Schema(description = "생년월일 (YYYYMMDD)", example = "19900101")
    Integer birthDate,

    @Schema(description = "성별", example = "MALE", allowableValues = {"MALE", "FEMALE"})
    String gender,

    @Schema(description = "푸시 알림 수신 동의", example = "true")
    boolean pushNotificationEnabled,

    @Schema(description = "마케팅 정보 수신 동의", example = "false")
    boolean marketingInfoEnabled,

    @Schema(description = "이벤트 정보 수신 동의", example = "true")
    boolean eventInfoEnabled
) {

    public MemberPersonalInfoUpdateCommand toCommand(Long memberId) {
        return new MemberPersonalInfoUpdateCommand(
            memberId,
            fullName,
            phoneNumber,
            birthDate,
            gender,
            pushNotificationEnabled,
            marketingInfoEnabled,
            eventInfoEnabled
        );
    }
}
