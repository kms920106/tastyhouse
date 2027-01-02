'use client'

import { toast } from '@/components/ui/AppToaster'
import { COMMON_ERROR_MESSAGES } from '@/constants/errors'
import {
  confirmPhoneVerificationCode,
  sendPhoneVerificationCode,
} from '@/actions/phone-verification'
import { useState, useTransition } from 'react'

export interface UsePhoneAuthOptions {
  onVerified?: (smsVerifyToken: string) => void
}

export interface UsePhoneAuthReturn {
  phone: string
  setPhone: (phone: string) => void
  verifyCode: string
  setVerifyCode: (code: string) => void
  isCodeVisible: boolean
  isVerified: boolean
  smsVerifyToken: string
  isSending: boolean
  isConfirming: boolean
  handleSendCode: () => void
  handleConfirmCode: () => void
  resetVerified: () => void
}

export function usePhoneAuth(options?: UsePhoneAuthOptions): UsePhoneAuthReturn {
  const [phone, setPhone] = useState('')
  const [verifyCode, setVerifyCode] = useState('')
  const [isCodeVisible, setIsCodeVisible] = useState(false)
  const [isVerified, setIsVerified] = useState(false)
  const [smsVerifyToken, setSmsVerifyToken] = useState('')
  const [isSending, startSending] = useTransition()
  const [isConfirming, startConfirming] = useTransition()

  const handleSendCode = () => {
    const rawPhone = phone.replace(/-/g, '')
    if (!rawPhone.match(/^01[0-9]{8,9}$/)) return

    startSending(async () => {
      try {
        const response = await sendPhoneVerificationCode({ phoneNumber: rawPhone })
        if (response?.error) {
          toast(response.error)
          return
        }
        setIsCodeVisible(true)
        toast('인증번호가 발송되었습니다.')
      } catch {
        toast(COMMON_ERROR_MESSAGES.MUTATION_ERROR)
      }
    })
  }

  const handleConfirmCode = () => {
    const rawPhone = phone.replace(/-/g, '')

    startConfirming(async () => {
      try {
        const { error, data } = await confirmPhoneVerificationCode({
          phoneNumber: rawPhone,
          verificationCode: verifyCode,
        })

        if (error) {
          toast(COMMON_ERROR_MESSAGES.API_FETCH_ERROR)
          return
        }

        if (!data) {
          toast(COMMON_ERROR_MESSAGES.MUTATION_ERROR)
          return
        }

        const { smsVerifyToken } = data

        if (!smsVerifyToken) {
          toast(COMMON_ERROR_MESSAGES.MUTATION_ERROR)
          return
        }

        setSmsVerifyToken(smsVerifyToken)
        setIsVerified(true)
        options?.onVerified?.(smsVerifyToken)
      } catch {
        toast(COMMON_ERROR_MESSAGES.MUTATION_ERROR)
      }
    })
  }

  const resetVerified = () => {
    setIsVerified(false)
    setSmsVerifyToken('')
  }

  return {
    phone,
    setPhone,
    verifyCode,
    setVerifyCode,
    isCodeVisible,
    isVerified,
    smsVerifyToken,
    isSending,
    isConfirming,
    handleSendCode,
    handleConfirmCode,
    resetVerified,
  }
}
