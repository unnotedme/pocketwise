import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from './api';

export const notificationKeys = {
  all: ['notifications'] as const,
  unread: ['notifications', 'unread'] as const,
  list: ['notifications', 'list'] as const,
  preferences: ['notifications', 'preferences'] as const,
};

export const useUnreadCount = () =>
  useQuery({
    queryKey: notificationKeys.unread,
    queryFn: async () => (await api.notifications.unreadCount()).unreadCount,
    refetchInterval: 60_000,
  });

export const useNotificationList = () =>
  useQuery({ queryKey: notificationKeys.list, queryFn: () => api.notifications.list({ size: 50 }) });

export const useNotificationPreferences = () =>
  useQuery({ queryKey: notificationKeys.preferences, queryFn: () => api.notifications.preferences() });

export function useMarkRead() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string | 'all') => (id === 'all' ? api.notifications.markAllRead() : api.notifications.markRead(id)),
    onSettled: () => qc.invalidateQueries({ queryKey: notificationKeys.all }),
  });
}
