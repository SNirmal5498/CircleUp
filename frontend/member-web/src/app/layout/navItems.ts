export type NavIconKey =
  | 'home'
  | 'workspace'
  | 'profile'
  | 'groups'
  | 'invitations'
  | 'expenses'
  | 'events'
  | 'media'
  | 'location'
  | 'notifications'
  | 'calls';

export interface RegisteredNavItem {
  label: string;
  to: string;
  icon: NavIconKey;
}

export interface UpcomingNavItem {
  label: string;
  icon: NavIconKey;
}

export interface UpcomingNavGroup {
  section: string;
  items: UpcomingNavItem[];
}

export const REGISTERED_NAV_ITEMS: RegisteredNavItem[] = [
  { label: 'Dashboard', to: '/dashboard', icon: 'home' },
  { label: 'Member Workspace', to: '/workspace', icon: 'workspace' },
  { label: 'Media', to: '/media', icon: 'media' },
];

export const UPCOMING_NAV_GROUPS: UpcomingNavGroup[] = [
  {
    section: 'Social',
    items: [
      { label: 'Profile', icon: 'profile' },
      { label: 'Groups', icon: 'groups' },
      { label: 'Invitations', icon: 'invitations' },
      { label: 'Events', icon: 'events' },
    ],
  },
  {
    section: 'Shared Life',
    items: [
      { label: 'Expenses', icon: 'expenses' },
      { label: 'Location', icon: 'location' },
      { label: 'Notifications', icon: 'notifications' },
      { label: 'Calls', icon: 'calls' },
    ],
  },
];
