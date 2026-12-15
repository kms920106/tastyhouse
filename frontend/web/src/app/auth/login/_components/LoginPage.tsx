import { Suspense } from 'react'
import LoginCredentialForm from './LoginCredentialForm'
import LoginErrorToast from './LoginErrorToast'
import LoginHeader from './LoginHeader'
import LoginNavLinks from './LoginNavLinks'
import LoginSocialButtons from './LoginSocialButtons'

export default function LoginPage() {
  return (
    <>
      <Suspense fallback={null}>
        <LoginErrorToast />
      </Suspense>
      <LoginHeader />
      <div className="px-[15px] py-[30px]">
        <LoginCredentialForm />
        <LoginNavLinks />
        <LoginSocialButtons />
      </div>
    </>
  )
}
