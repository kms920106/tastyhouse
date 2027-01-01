import { memberRepository } from '@/domains/member/member.repository'
import type { OrderMethodType } from '@/domains/order'
import { shopRepository } from '@/domains/shop/shop.repository'
import ShopOrderCheckoutContentClient from './ShopOrderCheckoutContentClient'
import FetchErrorState from '@/components/ui/FetchErrorState'
import { COMMON_ERROR_MESSAGES } from '@/constants/errors'

interface Props {
  shopId: number
  orderMethod: OrderMethodType
  /** 장바구니에서 넘어온 수령 예약 시각(슬롯 startAt). 미선택이면 null */
  scheduledAt: string | null
}

export default async function ShopOrderCheckoutContent({
  shopId,
  orderMethod,
  scheduledAt,
}: Props) {
  const [shopResult, memberResult, couponsResult, usablePointResult, orderMethodsResult] =
    await Promise.all([
      shopRepository.getShopDetail(shopId),
      memberRepository.getMyPersonalInfo(),
      memberRepository.getMyAvailableCoupons(),
      memberRepository.getMyUsablePoint(),
      shopRepository.getShopOrderMethods(shopId),
    ])

  if (
    shopResult.error ||
    !shopResult.data ||
    memberResult.error ||
    !memberResult.data ||
    couponsResult.error ||
    !couponsResult.data ||
    usablePointResult.error ||
    !usablePointResult.data
  ) {
    return <FetchErrorState message={COMMON_ERROR_MESSAGES.API_FETCH_ERROR} />
  }

  // 첫 화면의 수령시간 문구만 정하는 값이다. 조회에 실패해도 화면을 막지 않고, 최종 판정은 서버가 한다.
  const initialImmediateOrderable =
    orderMethodsResult.data?.orderMethods.find((method) => method.code === orderMethod)
      ?.orderable ?? true

  return (
    <ShopOrderCheckoutContentClient
      shop={shopResult.data}
      member={memberResult.data}
      availableCoupons={couponsResult.data}
      usablePoints={usablePointResult.data.usablePoints}
      orderMethod={orderMethod}
      scheduledOrderEnabled={shopResult.data.scheduledOrderEnabled}
      initialScheduledAt={scheduledAt}
      initialImmediateOrderable={initialImmediateOrderable}
    />
  )
}
