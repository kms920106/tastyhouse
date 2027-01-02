import 'server-only'

import { api } from '@/lib/api'
import {
  ConfirmVerificationCodeRequest,
  PhoneVerifyTokenResponse,
  SendVerificationCodeRequest,
} from './phone-verification.dto'

const ENDPOINT = '/api/sms-verifications'

// 문자 업체 호출 1회(연결 5초+읽기 10초) 최악값 15초에 여유를 더한 값.
// 기본 3초를 쓰면 문자는 발송됐는데 web은 실패로 보여주고 인증번호 입력칸을 열지 않는다
const SEND_TIMEOUT_MS = 20000

export const phoneVerificationRepository = {
  // 인증번호 발송 (POST /v1/send)
  async sendVerificationCode(data: SendVerificationCodeRequest) {
    return api.post<void>(`${ENDPOINT}/v1/send`, data, { timeout: SEND_TIMEOUT_MS })
  },
  // 인증번호 확인 (POST /v1/confirm)
  async confirmVerificationCode(data: ConfirmVerificationCodeRequest) {
    return api.post<PhoneVerifyTokenResponse>(`${ENDPOINT}/v1/confirm`, data)
  },
}
