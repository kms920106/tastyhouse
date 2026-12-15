import { getLoginDeniedErrorQueryKey } from '@/domains/auth'
import { PAGE_PATHS } from '@/lib/paths'

// 탈퇴·정지로 거부된 소셜 로그인은 사유별 키로, 그 밖의 실패는 provider별 기본 실패 URL로 보낸다.
export function resolveSocialLoginFailedUrl(
  errorCode: string | undefined,
  loginFailedUrl: URL,
  requestUrl: string,
): URL {
  const deniedQueryKey = getLoginDeniedErrorQueryKey(errorCode)
  if (!deniedQueryKey) return loginFailedUrl
  return new URL(`${PAGE_PATHS.AUTH_LOGIN}?error=${deniedQueryKey}`, requestUrl)
}
