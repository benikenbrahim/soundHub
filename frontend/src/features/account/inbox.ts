// Keep the original Firestore order within each group and never mutate the shared snapshot.
export function inboxItems<T extends { read: boolean }>(notices: readonly T[], onlyUnread: boolean, unreadFirst = false) {
  if (onlyUnread) return notices.filter(item => !item.read)
  if (unreadFirst) return [...notices].sort((a, b) => Number(a.read) - Number(b.read))
  return notices
}
