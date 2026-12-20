import { PendingModule } from '@/components/pending-module';

export default function AddScreen() {
  return <PendingModule title="Quick add" icon="add-circle-outline" phase={2} summary="Add an expense in a few seconds: amount and description are all you need." />;
}
