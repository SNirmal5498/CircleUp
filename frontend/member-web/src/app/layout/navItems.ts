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
  { label: 'Profile', to: '/profile', icon: 'profile' },
  { label: 'Groups', to: '/groups', icon: 'groups' },
  { label: 'Invitations', to: '/invitations', icon: 'invitations' },
  { label: 'Media', to: '/media', icon: 'media' },
  { label: 'Expenses', to: '/expenses', icon: 'expenses' },
];

export const UPCOMING_NAV_GROUPS: UpcomingNavGroup[] = [
  {
    section: 'Social',
    items: [
      { label: 'Events', icon: 'events' },
    ],
  },
  {
    section: 'Shared Life',
    items: [
      { label: 'Location', icon: 'location' },
      { label: 'Notifications', icon: 'notifications' },
      { label: 'Calls', icon: 'calls' },
    ],
  },
];
