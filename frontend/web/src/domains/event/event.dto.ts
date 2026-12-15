import type { EventStatus } from './event.types'

export interface EventListQuery {
  status: EventStatus
  page: number
  size: number
}

export interface EventListItemResponse {
  id: number
  name: string
  thumbnailImageUrl: string | null
  startAt: string
  endAt: string
}

export interface EventDetailResponse {
  bannerImageUrl: string | null
}

export interface EventAnnouncementListItemResponse {
  id: number
  name: string
  content: string
  announcedAt: string
}
