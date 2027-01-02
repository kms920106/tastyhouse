export type SocialProvider = 'KAKAO' | 'NAVER' | 'FACEBOOK' | 'APPLE'

export type SocialLoginStatus = 'LOGIN' | 'NEEDS_SIGN_UP' | 'NEEDS_LINKING'

export type SocialLinkStatus = 'LOGIN' | 'NEEDS_SIGN_UP'

// 로그인 거부(탈퇴·정지) 에러 코드 — backend DomainErrorCode.MEMBER_WITHDRAWN / MEMBER_SUSPENDED
export type LoginDeniedErrorCode = 'MEMBER_WITHDRAWN' | 'MEMBER_SUSPENDED'

// 가입 실패 후 다시 확인받아야 하는 입력 항목
export type SignupRetryField = 'email' | 'phone' | 'nickname'
