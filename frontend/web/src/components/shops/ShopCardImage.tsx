import { cn } from '@/lib/utils'
import OptionalImage from '@/components/ui/OptionalImage'

interface Props {
  src: string | null
  alt: string
  className?: string
}

export function ShopCardImage({ src, alt, className }: Props) {
  return (
    <div className={cn('relative mb-[15px] aspect-square overflow-hidden bg-gray-100', className)}>
      <OptionalImage
        src={src}
        alt={alt}
        fill
        sizes="(max-width: 768px) 50vw, 33vw"
        className="object-cover transition-transform duration-300"
      />
    </div>
  )
}
