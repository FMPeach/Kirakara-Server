import { queryOptions } from '@tanstack/react-query';
import { getSystemStatus } from '@/services/kirakara/systemController';

export function systemStatusQueryOptions() {
  return queryOptions({
    queryKey: ['system-status'] as const,
    queryFn: () => getSystemStatus(),
    refetchInterval: 30_000,
  });
}
