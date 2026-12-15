'use client'

import {
  ShopCard,
  ShopCardContent,
  ShopCardDeliveryTip,
  ShopCardHeader,
  ShopCardImage,
  ShopCardMinOrder,
  ShopCardName,
  ShopCardRating,
  ShopCardStation,
  ShopCardStats,
  ShopCardTags,
} from '@/components/shops/ShopCard'
import { getShopFoodTypeCodeName } from '@/domains/shop/shop.constants'
import type { ShopFoodType } from '@/domains/shop/shop.types'

interface Props {
  id: number
  name: string
  imageUrl: string | null
  stationName: string
  rating: number
  reviewCount: number
  bookmarkCount: number
  foodTypes: ShopFoodType[]
  /** 가게 최소주문금액. 0이면 미설정이라 노출하지 않는다 */
  minOrderAmount: number
  /** 배달팁 하한. 상한과 함께 0이면 노출하지 않는다 */
  minDeliveryTip: number
  /** 배달팁 상한 (고객 주소 확정 전) */
  maxDeliveryTip: number
}

export default function ShopListItem({
  id,
  name,
  imageUrl,
  stationName,
  rating,
  reviewCount,
  bookmarkCount,
  foodTypes,
  minOrderAmount,
  minDeliveryTip,
  maxDeliveryTip,
}: Props) {
  const foodNames = foodTypes.map((foodType) => getShopFoodTypeCodeName(foodType))

  return (
    <li key={id}>
      <ShopCard shopId={id}>
        <ShopCardImage src={imageUrl} alt={name} />
        <ShopCardContent>
          <ShopCardHeader>
            <ShopCardStation>{stationName}</ShopCardStation>
            <ShopCardRating value={rating} />
          </ShopCardHeader>
          <ShopCardName>{name}</ShopCardName>
          <ShopCardStats reviewCount={reviewCount} bookmarkCount={bookmarkCount} />
          <ShopCardMinOrder value={minOrderAmount} />
          <ShopCardDeliveryTip min={minDeliveryTip} max={maxDeliveryTip} />
          <ShopCardTags tags={foodNames} variant="secondary" />
        </ShopCardContent>
      </ShopCard>
    </li>
  )
}
