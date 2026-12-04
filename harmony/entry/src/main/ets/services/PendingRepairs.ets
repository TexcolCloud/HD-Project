import { Repair } from '../models/ApiModels';

export function pendingRepairPaths(): string[] {
  const paths: string[] = [];
  for (const status of ['SUBMITTED', 'ACCEPTED', 'PROCESSING', 'PENDING_CONFIRMATION']) {
    for (const priority of ['URGENT', 'NORMAL']) {
      paths.push('/repairs?pageSize=3&status=' + status + '&priority=' + priority);
    }
  }
  return paths;
}

function rank(order: Repair): number {
  return (order.status === 'SUBMITTED' ? 0 : 2) + (order.priority === 'URGENT' ? 0 : 1);
}

export function prioritizedPendingRepairs(groups: Repair[][], limit: number): Repair[] {
  const unique: Map<string, Repair> = new Map<string, Repair>();
  for (const group of groups) for (const order of group) unique.set(order.id, order);
  return Array.from(unique.values()).sort((a: Repair, b: Repair): number => {
    return rank(a) - rank(b) || new Date(b.submittedAt).getTime() - new Date(a.submittedAt).getTime();
  }).slice(0, limit);
}
