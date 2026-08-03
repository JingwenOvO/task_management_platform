export function filterAnnotators(users, qualificationStatus, searchText) {
  const query = (searchText || '').trim().toLocaleLowerCase()
  return users.filter(user => {
    if (user.role !== 'ANNOTATOR' || user.qualificationStatus !== qualificationStatus) return false
    if (!query) return true
    return user.displayName.toLocaleLowerCase().includes(query)
      || user.username.toLocaleLowerCase().includes(query)
  })
}
