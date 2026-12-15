import Image, { type ImageProps } from 'next/image'

type Props = Omit<ImageProps, 'src'> & {
  src: string | null | undefined
}

export default function OptionalImage({ src, alt, ...props }: Props) {
  if (!src) return null
  return <Image src={src} alt={alt} {...props} />
}
