'use client'

import IconLink from '@/components/ui/IconLink'
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from '@/components/ui/shadcn/sheet'
import { SidebarContent, SidebarHeader, useSidebar } from '@/components/ui/shadcn/sidebar'
import { PAGE_PATHS } from '@/lib/paths'
import Icon from '@/components/ui/Icon'
import { useEffect, useState } from 'react'
import MenuSidebarBanners from './MenuSidebarBanners'
import MenuSidebarFoodTypes from './MenuSidebarFoodTypes'
import MenuSidebarProfile from './MenuSidebarProfile'

interface Props {
  isLoggedIn: boolean
}

function MenuSidebarContent({ isLoggedIn }: Props) {
  const { setOpenMobile } = useSidebar()

  return (
    <>
      <SidebarHeader className="gap-0 p-0">
        <div className="flex items-center justify-end gap-[18px] p-[15px]">
          <IconLink href={PAGE_PATHS.SETTING} className="w-[18px] h-[18px]">
            <Icon name="setting-black" />
          </IconLink>
          <IconLink href={PAGE_PATHS.SEARCH} className="w-[18px] h-[18px]">
            <Icon name="search" className="h-[18px] object-contain" />
          </IconLink>
          <button
            onClick={() => setOpenMobile(false)}
            className="flex items-center justify-center w-[18px] h-[18px]"
          >
            <Icon name="close" />
          </button>
        </div>
      </SidebarHeader>
      <SidebarContent className="p-0 flex flex-col overflow-y-auto">
        <MenuSidebarProfile isLoggedIn={isLoggedIn} />
        <MenuSidebarFoodTypes />
        <MenuSidebarBanners />
      </SidebarContent>
    </>
  )
}

export default function MenuSidebar({ isLoggedIn }: Props) {
  const { openMobile, setOpenMobile } = useSidebar()
  const [hasOpened, setHasOpened] = useState(false)

  useEffect(() => {
    if (openMobile) {
      setHasOpened(true)
    }
  }, [openMobile])

  return (
    <Sheet open={openMobile} onOpenChange={setOpenMobile}>
      <SheetContent
        side="left"
        data-sidebar="sidebar"
        data-slot="sidebar"
        className="bg-sidebar text-sidebar-foreground w-full p-0 [&>button]:hidden"
      >
        <SheetHeader className="sr-only">
          <SheetTitle>메뉴</SheetTitle>
          <SheetDescription>메뉴 사이드바</SheetDescription>
        </SheetHeader>
        <div className="flex h-full w-full flex-col">
          {hasOpened && <MenuSidebarContent isLoggedIn={isLoggedIn} />}
        </div>
      </SheetContent>
    </Sheet>
  )
}
