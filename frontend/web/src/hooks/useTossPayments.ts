'use client'

import type { TossPaymentsPayment } from '@tosspayments/tosspayments-sdk'
import { ANONYMOUS, loadTossPayments } from '@tosspayments/tosspayments-sdk'
import { useEffect, useState } from 'react'
import { env } from '@/lib/env'

const TOSS_CLIENT_KEY = env.NEXT_PUBLIC_TOSSPAY_CLIENT_KEY

export function useTossPayments() {
  const [tossPayment, setTossPayment] = useState<TossPaymentsPayment | null>(null)

  useEffect(() => {
    async function initTossPayments() {
      try {
        const tossPayments = await loadTossPayments(TOSS_CLIENT_KEY)
        // 일회성 카드 결제만 하므로 구매자를 식별하지 않는다. 고정 키를 쓰면 모든 회원이 토스에서 한 구매자로 묶인다.
        // 자동결제·브랜드페이를 도입하면 회원마다 추측할 수 없는 키(UUID)를 서버에서 발급해야 한다.
        const payment = tossPayments.payment({ customerKey: ANONYMOUS })
        setTossPayment(payment)
      } catch (error) {
        console.error('토스페이먼츠 초기화 실패:', error)
      }
    }

    initTossPayments()
  }, [])

  return { tossPayment }
}
