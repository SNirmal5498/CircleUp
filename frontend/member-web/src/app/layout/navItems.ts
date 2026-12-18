export interface RegisteredNavItem {
  label: string;
  to: string;
}

export interface PlannedFeatureSlot {
  label: string;
  owner: string;
}

export const REGISTERED_NAV_ITEMS: RegisteredNavItem[] = [
  { label: 'Dashboard', to: '/' },
  { label: 'Member Workspace', to: '/workspace' },
];

export const PLANNED_FEATURE_SLOTS: PlannedFeatureSlot[] = [
  { label: 'Profile', owner: 'Agent 2' },
  { label: 'Groups', owner: 'Agent 2' },
  { label: 'Invitations', owner: 'Agent 2' },
  { label: 'Expenses', owner: 'Agent 3' },
  { label: 'Events', owner: 'Agent 3' },
  { label: 'Media', owner: 'Agent 4' },
  { label: 'Location', owner: 'Agent 4' },
  { label: 'Notifications', owner: 'Agent 4' },
  { label: 'Calls', owner: 'Agent 4' },
];
