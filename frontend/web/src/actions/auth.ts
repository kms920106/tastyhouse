'use server'

import {
  getSignupRetryField,
  isLoginDeniedErrorCode,
  isSignupGuidedErrorCode,
  isSocialTempTokenExpiredErrorCode,
  SOCIAL_SIGNUP_EXPIRED_MESSAGE,
  SocialProfile,
} from '@/domains/auth'
import type { LoginDeniedErrorCode, SignupRetryField } from '@/domains/auth'
import { authRepository } from '@/domains/auth/auth.repository'
import type { SocialProvider } from '@/domains/auth/auth.types'
import type { MemberGender } from '@/domains/member'
import { AUTH_COOKIE_KEYS, getTokenMaxAge, TOKEN_MAX_AGE } from '@/lib/auth-config'
import { PAGE_PATHS } from '@/lib/paths'
import { revalidatePath } from 'next/cache'
import { cookies } from 'next/headers'
import { redirect } from 'next/navigation'

function validateLoginInput(username: string, password: string): string | null {
  if (!username?.trim()) {
    return '아이디를 입력해 주세요.'
  }
  if (!password?.trim()) {
    return '비밀번호를 입력해 주세요.'
  }
  return null
}

// 로그인 거부(탈퇴·정지) 응답이면 backend 문구를, 그 밖은 기본 문구를 돌려준다.
function resolveLoginFailureMessage(
  response: { error?: string; errorCode?: string },
  deniedCodes: readonly LoginDeniedErrorCode[],
  fallback: string,
): string {
  const { error, errorCode } = response
  if (error && isLoginDeniedErrorCode(errorCode) && deniedCodes.includes(errorCode)) {
    return error
  }
  return fallback
}

const SIGN_UP_ERROR = '회원가입에 실패했습니다. 다시 시도해 주세요.'

function resolveSignupFailure(response: { error?: string; errorCode?: string }): SignupResult {
  const { error, errorCode } = response
  if (!error || !isSignupGuidedErrorCode(errorCode)) {
    return { success: false, error: SIGN_UP_ERROR }
  }
  return { success: false, error, retryField: getSignupRetryField(errorCode) ?? undefined }
}

// 소셜 가입 2단계에는 휴대폰 입력칸이 없고 임시 토큰이 휴대폰 토큰보다 먼저 만료되므로,
// 휴대폰 문제는 소셜 로그인부터 다시 하게 한다.
function resolveSocialSignUpFailure(response: {
  error?: string
  errorCode?: string
}): SocialSignUpResult {
  const { error, errorCode } = response
  if (
    isSocialTempTokenExpiredErrorCode(errorCode) ||
    errorCode === 'MEMBER_SIGNUP_PHONE_REQUIRED'
  ) {
    return { success: false, error: SOCIAL_SIGNUP_EXPIRED_MESSAGE, restartLogin: true }
  }
  if (error && errorCode === 'SOCIAL_ACCOUNT_ALREADY_REGISTERED') {
    return { success: false, error, restartLogin: true }
  }
  const { retryField, ...failure } = resolveSignupFailure(response)
  return retryField === 'phone' ? { ...failure, restartLogin: true } : { ...failure, retryField }
}

export type LoginResult = {
  success: false
  error: string
}

export async function loginFormAction(
  _prevState: LoginResult | null,
  formData: FormData,
): Promise<LoginResult> {
  const username = formData.get('username')?.toString() ?? ''
  const password = formData.get('password')?.toString() ?? ''
  const rememberMe = formData.get('rememberMe') === 'true'

  const validationError = validateLoginInput(username, password)
  if (validationError) {
    return { success: false, error: validationError }
  }

  const loginResponse = await authRepository.login({ username, password })
  const { data, error } = loginResponse

  if (error || !data) {
    return {
      success: false,
      error: resolveLoginFailureMessage(
        loginResponse,
        ['MEMBER_SUSPENDED'],
        '아이디 또는 비밀번호가 올바르지 않습니다.',
      ),
    }
  }

  const cookieStore = await cookies()
  const baseOptions = {
    httpOnly: true,
    secure: process.env.NODE_ENV === 'production',
    sameSite: 'lax' as const,
    path: '/',
  }

  const tokenMaxAge = getTokenMaxAge(rememberMe)

  const { accessToken, refreshToken } = data

  cookieStore.set(AUTH_COOKIE_KEYS.ACCESS_TOKEN, accessToken, {
    ...baseOptions,
    ...(rememberMe ? { maxAge: tokenMaxAge.accessToken } : {}),
  })
  cookieStore.set(AUTH_COOKIE_KEYS.REFRESH_TOKEN, refreshToken, {
    ...baseOptions,
    ...(rememberMe ? { maxAge: tokenMaxAge.refreshToken } : {}),
  })

  if (rememberMe) {
    cookieStore.set(AUTH_COOKIE_KEYS.REMEMBER_ME, 'true', {
      ...baseOptions,
      httpOnly: false,
      maxAge: TOKEN_MAX_AGE.REMEMBER_ME,
    })
  }

  revalidatePath('/')
  redirect('/')
}

export async function logout() {
  try {
    await authRepository.logout()

    const cookieStore = await cookies()
    cookieStore.delete(AUTH_COOKIE_KEYS.ACCESS_TOKEN)
    cookieStore.delete(AUTH_COOKIE_KEYS.REFRESH_TOKEN)

    revalidatePath('/', 'layout')
  } catch (error) {
    console.error('[Server Action] Logout error:', error)
  }

  redirect(PAGE_PATHS.HOME)
}

export async function requestPasswordReset(username: string) {
  return authRepository.requestPasswordReset(username)
}

export async function verifyPasswordReset(username: string, verificationCode: string) {
  return authRepository.verifyPasswordReset({ username, verificationCode })
}

export async function verifyPasswordResetForEmailField(
  email: string,
  verificationCode: string,
): Promise<{ error?: string; data?: { token: string } } | null> {
  const response = await verifyPasswordReset(email, verificationCode)
  if (!response || response.error) return response as { error: string } | null
  const token = response.data?.passwordResetToken
  return { data: { token: token ?? '' } }
}

export async function confirmPasswordReset(
  passwordResetToken: string,
  newPassword: string,
  newPasswordConfirm: string,
) {
  return authRepository.confirmPasswordReset({
    passwordResetToken,
    newPassword,
    newPasswordConfirm,
  })
}

async function setAuthCookies(accessToken: string, refreshToken: string) {
  const cookieStore = await cookies()
  const baseOptions = {
    httpOnly: true,
    secure: process.env.NODE_ENV === 'production',
    sameSite: 'lax' as const,
    path: '/',
  }
  cookieStore.set(AUTH_COOKIE_KEYS.ACCESS_TOKEN, accessToken, baseOptions)
  cookieStore.set(AUTH_COOKIE_KEYS.REFRESH_TOKEN, refreshToken, baseOptions)
}

export type SocialLinkAccountResult =
  | { success: true; status: 'LOGIN' }
  | {
      success: true
      status: 'NEEDS_SIGN_UP'
      tempToken: string
      socialProfile: SocialProfile | null
    }
  | { success: false; error: string; restartLogin?: boolean }

export async function socialLinkAccountAction(
  provider: SocialProvider,
  tempToken: string,
  smsVerifyToken: string,
): Promise<SocialLinkAccountResult> {
  const LINK_ERROR = '계정 연동에 실패했습니다. 다시 시도해 주세요.'

  const linkResponse = await authRepository.linkSocialAccount({
    provider,
    tempToken,
    smsVerifyToken,
  })
  const { data, error, errorCode } = linkResponse

  if (isSocialTempTokenExpiredErrorCode(errorCode)) {
    return { success: false, error: SOCIAL_SIGNUP_EXPIRED_MESSAGE, restartLogin: true }
  }

  if (error || !data) {
    return {
      success: false,
      error: resolveLoginFailureMessage(
        linkResponse,
        ['MEMBER_SUSPENDED', 'MEMBER_WITHDRAWN'],
        LINK_ERROR,
      ),
    }
  }

  const { status, jwt, socialProfile } = data

  // 기존 일반 계정과 소셜 계정 연동이 완료되었으므로 JWT를 쿠키에 저장하고 로그인 처리한다.
  if (status === 'LOGIN' && jwt) {
    await setAuthCookies(jwt.accessToken, jwt.refreshToken)
    revalidatePath('/')
    return { success: true, status: 'LOGIN' }
  }

  // 해당 전화번호로 가입된 계정이 없는 신규 고객이므로 회원가입 페이지로 안내한다.
  if (status === 'NEEDS_SIGN_UP' && tempToken) {
    return { success: true, status: 'NEEDS_SIGN_UP', tempToken, socialProfile }
  }

  return { success: false, error: LINK_ERROR }
}

export type PhoneLoginResult =
  | { success: true; needsSignUp: false }
  | { success: true; needsSignUp: true }
  | { success: false; error: string }

export async function phoneLoginAction(smsVerifyToken: string): Promise<PhoneLoginResult> {
  const { data, error } = await authRepository.phoneLogin({ smsVerifyToken })

  if (error || !data) {
    return { success: false, error: '휴대폰 인증 로그인에 실패했습니다. 다시 시도해 주세요.' }
  }

  const { needsSignUp, jwt } = data

  if (!needsSignUp && jwt) {
    await setAuthCookies(jwt.accessToken, jwt.refreshToken)
    revalidatePath('/')
    return { success: true, needsSignUp: false }
  }

  return { success: true, needsSignUp: true }
}

export type FacebookLoginResult =
  | { success: true; status: 'LOGIN' }
  | { success: true; status: 'NEEDS_SIGN_UP' | 'NEEDS_LINKING'; tempToken: string }
  | { success: false; error: string }

export async function facebookLoginAction(accessToken: string): Promise<FacebookLoginResult> {
  const facebookResponse = await authRepository.facebookLogin({ accessToken })
  const { data, error } = facebookResponse

  if (error || !data) {
    return {
      success: false,
      error: resolveLoginFailureMessage(
        facebookResponse,
        ['MEMBER_WITHDRAWN', 'MEMBER_SUSPENDED'],
        '페이스북 로그인에 실패했습니다. 다시 시도해 주세요.',
      ),
    }
  }

  const { status, jwt, tempToken } = data

  if (status === 'LOGIN' && jwt) {
    await setAuthCookies(jwt.accessToken, jwt.refreshToken)
    revalidatePath('/')
    return { success: true, status: 'LOGIN' }
  }

  if ((status === 'NEEDS_SIGN_UP' || status === 'NEEDS_LINKING') && tempToken) {
    return { success: true, status, tempToken }
  }

  return { success: false, error: '페이스북 로그인에 실패했습니다. 다시 시도해 주세요.' }
}

export type SocialSignUpResult = {
  success: false
  error: string
  retryField?: Exclude<SignupRetryField, 'phone'>
  restartLogin?: boolean
}

export async function socialSignUpAction({
  provider,
  tempToken,
  username,
  nickname,
  fullName,
  gender,
  birthDate,
  phoneNumber,
  smsVerifyToken,
  mailVerifyToken,
  pushNotificationEnabled,
  marketingInfoEnabled,
  eventInfoEnabled,
  referrerNickname,
}: {
  provider: SocialProvider
  tempToken: string
  username: string
  nickname: string
  fullName: string
  gender: MemberGender
  birthDate: number
  phoneNumber: string
  smsVerifyToken: string
  mailVerifyToken: string
  pushNotificationEnabled?: boolean
  marketingInfoEnabled?: boolean
  eventInfoEnabled?: boolean
  referrerNickname?: string
}): Promise<SocialSignUpResult | null> {
  const signUpResponse = await authRepository.signUpSocial({
    provider,
    tempToken,
    username,
    nickname,
    fullName,
    gender,
    birthDate,
    phoneNumber,
    smsVerifyToken,
    mailVerifyToken,
    pushNotificationEnabled,
    marketingInfoEnabled,
    eventInfoEnabled,
    referrerNickname,
  })
  const { data, error } = signUpResponse

  if (error || !data) {
    return resolveSocialSignUpFailure(signUpResponse)
  }

  const { accessToken, refreshToken } = data

  await setAuthCookies(accessToken, refreshToken)
  revalidatePath('/')
  return null
}

export type SignupResult = {
  success: false
  error: string
  retryField?: SignupRetryField
}

export async function signupFormAction(
  _prevState: SignupResult | null,
  formData: FormData,
): Promise<SignupResult> {
  const email = formData.get('email')?.toString() ?? ''
  const password = formData.get('password')?.toString() ?? ''
  const fullName = formData.get('fullName')?.toString() ?? ''
  const nickname = formData.get('nickname')?.toString() ?? ''
  const phoneNumber = (formData.get('phoneNumber')?.toString() ?? '').replace(/-/g, '')
  const birthYear = formData.get('birthYear')?.toString() ?? ''
  const birthMonth = formData.get('birthMonth')?.toString().padStart(2, '0') ?? ''
  const birthDay = formData.get('birthDay')?.toString().padStart(2, '0') ?? ''
  const birthDate =
    birthYear && birthMonth && birthDay ? `${birthYear}${birthMonth}${birthDay}` : ''
  const gender = formData.get('gender')?.toString() ?? ''
  const referrerNickname = formData.get('verifiedReferrerNickname')?.toString() ?? ''
  const mailVerifyToken = formData.get('mailVerifyToken')?.toString() ?? ''
  const smsVerifyToken = formData.get('smsVerifyToken')?.toString() ?? ''
  const agreedMarketing = formData.has('agreedMarketing')
  const agreedPushNotification = formData.has('agreedPushNotification')

  const signupResponse = await authRepository.signup({
    username: email,
    password,
    fullName,
    nickname,
    phoneNumber,
    birthDate: Number(birthDate),
    gender,
    referrerNickname: referrerNickname || undefined,
    marketingInfoEnabled: agreedMarketing,
    eventInfoEnabled: agreedMarketing,
    pushNotificationEnabled: agreedPushNotification,
    mailVerifyToken,
    smsVerifyToken,
  })

  if (signupResponse.error) {
    return resolveSignupFailure(signupResponse)
  }

  redirect('/auth/signup/complete')
}
