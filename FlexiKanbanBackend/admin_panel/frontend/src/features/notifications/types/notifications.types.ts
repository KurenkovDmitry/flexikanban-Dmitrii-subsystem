export interface NotificationSlot {
  id: string;
  hour: number;
  minute: number;
  label: string;
}

export interface NotificationGridResponse {
  slots: NotificationSlot[];
  affected_users?: number;
}
