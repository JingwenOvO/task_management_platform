export function formatPackageProgress(done, total) {
  const resolvedDone = Number(done) || 0
  const resolvedTotal = Number(total) || 0
  const percent = resolvedTotal ? Math.round(resolvedDone * 100 / resolvedTotal) : 0
  return `${resolvedDone}/${resolvedTotal}（${percent}%）`
}
