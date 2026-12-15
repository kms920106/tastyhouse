import type { LoginDeniedErrorCode } from './auth.types'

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
