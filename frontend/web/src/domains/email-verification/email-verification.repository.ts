import 'server-only'

import { api } from '@/lib/api'
import {
  ConfirmEmailVerificationCodeRequest,
  EmailVerifyTokenResponse,
  SendEmailVerificationCodeRequest,
} from './email-verification.dto'

const ENDPOINT = '/api/mail-verifications'

// backend는 메일 서버 전송이 끝난 뒤 응답하며, 전송에 3초를 넘기기도 한다.
// 기본 3초를 쓰면 메일은 발송됐는데 web은 실패로 보여주고 인증번호 입력칸을 열지 않는다
const SEND_TIMEOUT_MS = 20000

export const emailVerificationRepository = {
  // 인증번호 발송
  async sendVerificationCode(data: SendEmailVerificationCodeRequest) {
    return api.post<void>(`${ENDPOINT}/v1/send`, data, { timeout: SEND_TIMEOUT_MS })
  },
  // 인증번호 확인
  async confirmVerificationCode(data: ConfirmEmailVerificationCodeRequest) {
    return api.post<EmailVerifyTokenResponse>(`${ENDPOINT}/v1/confirm`, data)
  },
}
