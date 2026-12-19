export interface AdminNavItem {
  label: string;
  to: string;
}

export interface PlannedAdminFeatureSlot {
  label: string;
  owner: string;
}

export const ADMIN_NAV_ITEMS: AdminNavItem[] = [
  { label: 'Admin Dashboard', to: '/dashboard' },
  { label: 'Admin Console', to: '/console' },
];

export const PLANNED_ADMIN_FEATURE_SLOTS: PlannedAdminFeatureSlot[] = [
  { label: 'Platform Rules', owner: 'Agent 3' },
  { label: 'Moderation Reports', owner: 'Agent 4' },
];
