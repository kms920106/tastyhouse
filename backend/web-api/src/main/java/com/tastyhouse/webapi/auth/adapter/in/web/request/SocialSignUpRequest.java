package com.tastyhouse.webapi.auth.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "소셜 회원가입 요청")
public record SocialSignUpRequest(

    @Schema(description = "소셜 로그인 제공자", example = "KAKAO", allowableValues = {"KAKAO", "NAVER", "FACEBOOK", "GOOGLE", "APPLE"})
    @NotBlank(message = "소셜 로그인 제공자를 입력해주세요.")
    String provider,

    @Schema(description = "소셜 로그인 응답에서 발급된 임시 토큰 (10분 유효)", example = "550e8400-e29b-41d4-a716-446655440000")
    @NotBlank(message = "소셜 임시 토큰을 입력해주세요.")
    String tempToken,

    @Schema(description = "사용자 아이디 (이메일 형식)", example = "user@example.com")
    @NotBlank(message = "아이디를 입력해주세요.")
    @Pattern(
        regexp = "^[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}$",
        message = "유효한 이메일 형식으로 입력해주세요."
    )
    @Size(max = 50, message = "아이디는 50자 이하로 입력해주세요.")
    String username,

    @Schema(description = "닉네임 (2~20자)", example = "맛집탐험가")
    @NotBlank(message = "닉네임을 입력해주세요.")
    @Size(min = 2, max = 20, message = "닉네임은 2~20자로 입력해주세요.")
    String nickname,

    @Schema(description = "이름", example = "홍길동")
    @NotBlank(message = "이름을 입력해주세요.")
    @Size(max = 100, message = "이름은 100자 이하로 입력해주세요.")
    String fullName,

    @Schema(description = "성별", example = "MALE", allowableValues = {"MALE", "FEMALE"})
    @NotBlank(message = "성별을 선택해주세요.")
    String gender,

    @Schema(description = "생년월일 (YYYYMMDD 형식)", example = "19900101")
    @NotNull(message = "생년월일을 입력해주세요.")
    Integer birthDate,

    @NotNull(message = "휴대폰번호를 입력해주세요.")
    @Pattern(regexp = "^01[0-9]{8,9}$", message = "올바른 휴대폰번호 형식이 아닙니다.")
    @Schema(description = "휴대폰번호 (숫자만, 01로 시작하는 10~11자리)", example = "01012345678", requiredMode = Schema.RequiredMode.REQUIRED)
    String phoneNumber,

    @Schema(description = "푸시 알림 수신 동의", example = "true")
    boolean pushNotificationEnabled,

    @Schema(description = "마케팅 정보 수신 동의", example = "false")
    boolean marketingInfoEnabled,

    @Schema(description = "이벤트 정보 수신 동의", example = "false")
    boolean eventInfoEnabled,

    @Schema(description = "SMS 휴대폰 인증 토큰 (필수)", requiredMode = Schema.RequiredMode.REQUIRED)
    String smsVerifyToken,

    @Schema(description = "이메일 인증 토큰 (필수)", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "이메일 인증 토큰을 입력해주세요.")
    String mailVerifyToken,

    @Schema(description = "추천인 닉네임 (선택)", example = "맛집탐험가")
    @Size(min = 2, max = 20, message = "추천인 닉네임은 2~20자로 입력해주세요.")
    String referrerNickname
) {

    public com.tastyhouse.application.auth.port.in.AuthSocialSignUpCommand toCommand() {
        return new com.tastyhouse.application.auth.port.in.AuthSocialSignUpCommand(
            provider, tempToken, username, nickname, fullName, gender, birthDate, phoneNumber,
            pushNotificationEnabled, marketingInfoEnabled, eventInfoEnabled,
            smsVerifyToken, mailVerifyToken, referrerNickname
        );
    }
}
