import OptionalImage from '@/components/ui/OptionalImage'

interface Props {
  imageUrl: string | null
  priority?: boolean
}

export default function ReviewThumbnail({ imageUrl, priority }: Props) {
  return (
    <div className="relative aspect-square overflow-hidden bg-line">
      <OptionalImage
        src={imageUrl}
        alt="리뷰 이미지"
        fill
        sizes="33vw"
        className="object-cover"
        priority={priority}
      />
    </div>
  )
}
