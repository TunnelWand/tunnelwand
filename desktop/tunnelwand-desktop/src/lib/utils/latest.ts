/**
 * For a search that runs on every keystroke: call it when a request starts, and
 * ask the returned function whether that request is still the newest one.
 */
export function latestOnly(): () => () => boolean {
  let newest = 0;
  return () => {
    const mine = ++newest;
    return () => mine === newest;
  };
}
