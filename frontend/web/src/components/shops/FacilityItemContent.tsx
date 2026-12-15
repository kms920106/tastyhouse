'use client'

import { cn } from '@/lib/utils'
import Image from 'next/image'

interface Props {
  name: string
  imageUrl: string
  isSelected: boolean
}

export default function FacilityItemContent({ name, imageUrl, isSelected }: Props) {
  return (
    <>
      <div className="relative flex items-center justify-center w-full h-12 mb-[15px]">
        <div className="relative w-8 h-[25px]">
          <Image src={imageUrl} alt={name} fill className="object-contain" sizes="32px" />
        </div>
      </div>
      <span
        className={cn(
          'text-xs leading-[12px] whitespace-nowrap',
          isSelected ? 'text-main' : 'text-[#cccccc] opacity-50',
        )}
      >
        {name}
      </span>
    </>
  )
}
