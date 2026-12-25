export type NavIconKey =
  | 'home'
  | 'profile'
  | 'groups'
  | 'invitations'
  | 'expenses'
  | 'events'
  | 'media'
  | 'location'
  | 'notifications'
  | 'calls'
  | 'reports';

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
  { label: 'Home', to: '/dashboard', icon: 'home' },
  { label: 'Groups', to: '/groups', icon: 'groups' },
  { label: 'Invitations', to: '/invitations', icon: 'invitations' },
  { label: 'Media', to: '/media', icon: 'media' },
  { label: 'Expenses', to: '/expenses', icon: 'expenses' },
  { label: 'Events', to: '/events', icon: 'events' },
  { label: 'Calls', to: '/calls', icon: 'calls' },
  { label: 'Notifications', to: '/notifications', icon: 'notifications' },
  { label: 'Reports', to: '/reports', icon: 'reports' },
  { label: 'Profile', to: '/profile', icon: 'profile' },
];

export const MOBILE_NAV_ITEMS: RegisteredNavItem[] = [
  { label: 'Home', to: '/dashboard', icon: 'home' },
  { label: 'Groups', to: '/groups', icon: 'groups' },
  { label: 'Invites', to: '/invitations', icon: 'invitations' },
  { label: 'Media', to: '/media', icon: 'media' },
  { label: 'Expenses', to: '/expenses', icon: 'expenses' },
];

export const UPCOMING_NAV_GROUPS: UpcomingNavGroup[] = [
  {
    section: 'Coming soon',
    items: [
      { label: 'Location', icon: 'location' },
    ],
  },
];
