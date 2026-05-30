/**
 * Join CSS class names while ignoring falsy fragments.
 */
export function classNames(...values: Array<string | false | null | undefined>): string {
  return values.filter(Boolean).join(' ');
}
