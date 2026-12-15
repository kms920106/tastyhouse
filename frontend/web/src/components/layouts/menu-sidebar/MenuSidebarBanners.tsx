'use client'

import { useSidebarBanners } from '@/domains/banner/banner.hook'
import OptionalImage from '@/components/ui/OptionalImage'
import Link from 'next/link'
import 'swiper/css'
import { Autoplay } from 'swiper/modules'
import { Swiper, SwiperSlide } from 'swiper/react'

const BANNER_IMAGE_SIZES =
  '(max-width: 460px) 384px, (max-width: 639px) 533px, (max-width: 767px) 320px, 214px'

export default function MenuSidebarBanners() {
  const { banners } = useSidebarBanners()

  return (
    <div className="relative w-full shrink-0 pb-10">
      <Swiper
        modules={[Autoplay]}
        autoplay={{ delay: 3000, disableOnInteraction: false }}
        spaceBetween={10}
        slidesPerView={1.2}
        centeredSlidesBounds={true}
        centeredSlides={true}
        initialSlide={0}
        className="w-full py-2"
      >
        {banners.map((banner, index) => (
          <SwiperSlide key={banner.id}>
            <div className="relative w-full aspect-[3/1] rounded-[5px] overflow-hidden bg-gray-100">
              {banner.linkUrl ? (
                <Link
                  href={banner.linkUrl}
                  rel="noopener noreferrer"
                  className="relative block w-full h-full"
                >
                  <OptionalImage
                    src={banner.imageUrl}
                    alt={banner.title}
                    fill
                    className="object-cover"
                    sizes={BANNER_IMAGE_SIZES}
                    priority={index === 0}
                  />
                </Link>
              ) : (
                <OptionalImage
                  src={banner.imageUrl}
                  alt={banner.title}
                  fill
                  className="object-cover"
                  sizes={BANNER_IMAGE_SIZES}
                  priority={index === 0}
                />
              )}
            </div>
          </SwiperSlide>
        ))}
      </Swiper>
    </div>
  )
}
