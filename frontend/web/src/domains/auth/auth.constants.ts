import type { LoginDeniedErrorCode, SignupRetryField } from './auth.types'

// 로그인 화면 `?error=` 쿼리 키 → 사용자 노출 문구
const LOGIN_ERROR_QUERY_MESSAGES: Record<string, string> = {
  member_withdrawn: '탈퇴한 계정입니다.',
  member_suspended: '이용이 정지된 계정입니다. 고객센터로 문의해 주세요.',
  kakao_login_failed: '소셜 로그인에 실패했습니다. 다시 시도해 주세요.',
  naver_login_failed: '소셜 로그인에 실패했습니다. 다시 시도해 주세요.',
  apple_login_failed: '소셜 로그인에 실패했습니다. 다시 시도해 주세요.',
  kakao_auth_failed: '소셜 로그인이 취소되었거나 인증에 실패했습니다.',
  naver_auth_failed: '소셜 로그인이 취소되었거나 인증에 실패했습니다.',
  apple_auth_failed: '소셜 로그인이 취소되었거나 인증에 실패했습니다.',
}

// 로그인 거부 에러 코드 → 로그인 화면 `?error=` 쿼리 키
const LOGIN_DENIED_ERROR_QUERY_KEYS: Record<LoginDeniedErrorCode, string> = {
  MEMBER_WITHDRAWN: 'member_withdrawn',
  MEMBER_SUSPENDED: 'member_suspended',
}

export const isLoginDeniedErrorCode = (
  errorCode: string | undefined,
): errorCode is LoginDeniedErrorCode =>
  errorCode !== undefined && Object.hasOwn(LOGIN_DENIED_ERROR_QUERY_KEYS, errorCode)

export const getLoginDeniedErrorQueryKey = (errorCode: string | undefined): string | null =>
  isLoginDeniedErrorCode(errorCode) ? LOGIN_DENIED_ERROR_QUERY_KEYS[errorCode] : null

export const getLoginErrorQueryMessage = (queryKey: string | null): string | null => {
  if (!queryKey) return null
  return Object.hasOwn(LOGIN_ERROR_QUERY_MESSAGES, queryKey)
    ? LOGIN_ERROR_QUERY_MESSAGES[queryKey]
    : null
}

// backend 문구를 그대로 보여 줄 가입 실패 에러 코드 → 다시 확인받을 입력 항목(없으면 null)
const SIGNUP_ERROR_RETRY_FIELDS: Record<string, SignupRetryField | null> = {
  MEMBER_USERNAME_DUPLICATED: 'email',
  MEMBER_EMAIL_AUTH_EXPIRED: 'email',
  MEMBER_EMAIL_MISMATCH: 'email',
  MEMBER_SIGNUP_EMAIL_REQUIRED: 'email',
  MEMBER_NICKNAME_DUPLICATED: 'nickname',
  MEMBER_PHONE_ALREADY_REGISTERED: 'phone',
  MEMBER_PHONE_MISMATCH: 'phone',
  MEMBER_SIGNUP_PHONE_REQUIRED: 'phone',
  REFERRAL_REFERRER_NOT_FOUND: null,
  REFERRAL_SELF_NOT_ALLOWED: null,
}

const SOCIAL_TEMP_TOKEN_EXPIRED_ERROR_CODES: readonly string[] = [
  'KAKAO_TEMP_TOKEN_EXPIRED',
  'NAVER_TEMP_TOKEN_EXPIRED',
  'FACEBOOK_TEMP_TOKEN_EXPIRED',
  'APPLE_TEMP_TOKEN_EXPIRED',
]

export const SOCIAL_SIGNUP_EXPIRED_MESSAGE =
  '인증 시간이 지났습니다. 소셜 로그인부터 다시 진행해 주세요.'

export const isSignupGuidedErrorCode = (errorCode: string | undefined): errorCode is string =>
  errorCode !== undefined && Object.hasOwn(SIGNUP_ERROR_RETRY_FIELDS, errorCode)

export const getSignupRetryField = (errorCode: string | undefined): SignupRetryField | null =>
  isSignupGuidedErrorCode(errorCode) ? SIGNUP_ERROR_RETRY_FIELDS[errorCode] : null

export const isSocialTempTokenExpiredErrorCode = (errorCode: string | undefined): boolean =>
  errorCode !== undefined && SOCIAL_TEMP_TOKEN_EXPIRED_ERROR_CODES.includes(errorCode)
