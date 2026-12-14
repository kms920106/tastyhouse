"use client";

import * as React from "react";

import { toast } from "sonner";

import { Alert, AlertDescription } from "@/components/ui/alert";
import {
  AlertDialog,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { Select, SelectContent, SelectGroup, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { updateOrderStatusAction } from "@/feature/order/actions";
import { ORDER_STATUS_OPTIONS } from "@/feature/order/constants";
import type { OrderListItem, OrderStatus } from "@/feature/order/domain";
import { ORDER_MESSAGE } from "@/feature/order/message";

interface OrderStatusDialogProps {
  order: OrderListItem | null;
  onOpenChange: (open: boolean) => void;
}

export function OrderStatusDialog({ order, onOpenChange }: OrderStatusDialogProps) {
  const [isPending, startTransition] = React.useTransition();
  const [status, setStatus] = React.useState<OrderStatus>(order?.orderStatus ?? "PENDING");
  const [syncedOrder, setSyncedOrder] = React.useState(order);

  if (order !== syncedOrder) {
    setSyncedOrder(order);
    if (order) {
      setStatus(order.orderStatus);
    }
  }

  const isCancelling = status === "CANCELLED" && order?.orderStatus !== "CANCELLED";

  function handleSave() {
    if (!order) return;
    startTransition(async () => {
      const { success, message } = await updateOrderStatusAction(order.id, { status });
      if (success) {
        toast.success(ORDER_MESSAGE.STATUS_UPDATE_SUCCESS);
        onOpenChange(false);
      } else {
        toast.error(message ?? ORDER_MESSAGE.STATUS_UPDATE_FAILED);
      }
    });
  }

  return (
    <AlertDialog open={order != null} onOpenChange={onOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>주문 상태를 변경하시겠습니까?</AlertDialogTitle>
          <AlertDialogDescription>
            {order ? `"${order.orderNumber}" 주문의 상태를 변경합니다. 허용된 단계로만 바꿀 수 있습니다.` : ""}
          </AlertDialogDescription>
        </AlertDialogHeader>

        <Select value={status} onValueChange={(value) => setStatus(value as OrderStatus)} disabled={isPending}>
          <SelectTrigger className="w-full">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectGroup>
              {ORDER_STATUS_OPTIONS.map((option) => (
                <SelectItem key={option.value} value={option.value}>
                  {option.label}
                </SelectItem>
              ))}
            </SelectGroup>
          </SelectContent>
        </Select>

        {isCancelling ? (
          <Alert variant="destructive">
            <AlertDescription>{ORDER_MESSAGE.CANCEL_WARNING}</AlertDescription>
          </Alert>
        ) : null}

        <AlertDialogFooter>
          <Button type="button" variant="outline" disabled={isPending} onClick={() => onOpenChange(false)}>
            취소
          </Button>
          <Button
            type="button"
            variant={isCancelling ? "destructive" : "default"}
            onClick={handleSave}
            disabled={isPending}
          >
            {isPending ? "처리 중..." : isCancelling ? "주문 취소" : "저장"}
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
