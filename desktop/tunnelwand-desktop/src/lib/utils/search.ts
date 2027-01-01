/**
 * Where pressing Enter in the search box should go. Null means stay: a page that
 * reacts to typing is already showing the results, with its folder and picker.
 */
export function searchSubmitPath(value: string, handledByPage: boolean): string | null {
  if (handledByPage) return null;
  const q = value.trim();
  return q ? `/search?q=${encodeURIComponent(q)}` : '/search';
}
