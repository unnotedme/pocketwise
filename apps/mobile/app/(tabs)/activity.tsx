import { PendingModule } from '@/components/pending-module';

export default function ActivityScreen() {
  return <PendingModule title="Activity" icon="swap-vertical-outline" phase={2} summary="Your transactions, with private and shared spending clearly marked." />;
}
