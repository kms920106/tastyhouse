'use client'

import type { ProductOptionGroup } from '@/domains/product'
import type { CartSelectedOption } from '@/lib/cart'
import { useCallback, useMemo, useState } from 'react'

/** 단일 선택 묶음에서 아무 옵션도 고르지 않은 상태 */
const UNSELECTED_OPTION_ID = -1

export function useProductOptionSelection(optionGroups: ProductOptionGroup[]) {
  // 일회용컵 보증금 옵션그룹은 추가금과 성격이 달라 화면에서 별도 섹션으로 분리해 보여준다.
  const normalOptionGroups = useMemo(
    () => optionGroups.filter((group) => group.groupType !== 'CUP_DEPOSIT'),
    [optionGroups],
  )
  const cupDepositOptionGroups = useMemo(
    () => optionGroups.filter((group) => group.groupType === 'CUP_DEPOSIT'),
    [optionGroups],
  )

  const [options, setOptions] = useState<Record<number, number | number[]>>(() => {
    const initial: Record<number, number | number[]> = {}
    optionGroups.forEach((group) => {
      if (group.multipleSelect) {
        initial[group.id] = []
      } else if (group.required) {
        const firstOption = group.options.find((opt) => !opt.soldOut)
        initial[group.id] = firstOption?.id ?? UNSELECTED_OPTION_ID
      } else {
        // 필수가 아닌 묶음을 미리 고르면 손님이 고르지 않은 추가금·보증금·할인이 붙는다.
        initial[group.id] = UNSELECTED_OPTION_ID
      }
    })
    return initial
  })

  const handleRadioSelect = useCallback(
    (groupId: number, optionId: number) => {
      const required = optionGroups.find((group) => group.id === groupId)?.required ?? false
      setOptions((prev) => {
        // 필수가 아닌 묶음은 고른 옵션을 다시 누르면 해제한다.
        const deselect = !required && prev[groupId] === optionId
        return { ...prev, [groupId]: deselect ? UNSELECTED_OPTION_ID : optionId }
      })
    },
    [optionGroups],
  )

  const handleCheckboxToggle = useCallback(
    (groupId: number, optionId: number, maxSelect: number | null) => {
      setOptions((prev) => {
        const current = prev[groupId] as number[]
        if (current.includes(optionId)) {
          return { ...prev, [groupId]: current.filter((id) => id !== optionId) }
        }
        // 점주가 최대 개수를 비워 두면 null 이고 제한이 없다는 뜻이다.
        if (maxSelect != null && current.length >= maxSelect) return prev
        return { ...prev, [groupId]: [...current, optionId] }
      })
    },
    [],
  )

  const getOptionsData = useCallback((): CartSelectedOption[] => {
    const result: CartSelectedOption[] = []
    optionGroups.forEach((group) => {
      const selected = options[group.id]
      if (group.multipleSelect) {
        const selectedIds = selected as number[]
        selectedIds.forEach((optionId) => {
          result.push({ groupId: group.id, optionId })
        })
      } else {
        const optionId = selected as number
        if (optionId !== UNSELECTED_OPTION_ID) result.push({ groupId: group.id, optionId })
      }
    })
    return result
  }, [optionGroups, options])

  return {
    options,
    handleRadioSelect,
    handleCheckboxToggle,
    getOptionsData,
    normalOptionGroups,
    cupDepositOptionGroups,
  }
}
