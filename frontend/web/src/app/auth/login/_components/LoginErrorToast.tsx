'use client'

import { toast } from '@/components/ui/AppToaster'
import { getLoginErrorQueryMessage } from '@/domains/auth'
import { usePathname, useRouter, useSearchParams } from 'next/navigation'
import { useEffect, useRef } from 'react'

// 소셜 콜백 라우트가 붙인 `?error=` 쿼리를 한 번만 토스트로 보여 주고 URL에서 지운다.
export default function LoginErrorToast() {
  const searchParams = useSearchParams()
  const router = useRouter()
  const pathname = usePathname()
  const shownRef = useRef(false)

  useEffect(() => {
    if (shownRef.current) return
    const message = getLoginErrorQueryMessage(searchParams.get('error'))
    if (!message) return
    shownRef.current = true

    const nextParams = new URLSearchParams(searchParams.toString())
    nextParams.delete('error')
    const nextQuery = nextParams.toString()

    // AppToaster는 layout에서 children 뒤에 마운트되어 이 effect보다 늦게 등록될 수 있으므로 다음 틱에 띄운다.
    // StrictMode 이중 실행은 shownRef로 막으므로 cleanup에서 타이머를 취소하지 않는다(취소하면 토스트가 사라진다).
    setTimeout(() => {
      toast(message)
      router.replace(nextQuery ? `${pathname}?${nextQuery}` : pathname, { scroll: false })
    }, 0)
  }, [searchParams, router, pathname])

  return null
}
