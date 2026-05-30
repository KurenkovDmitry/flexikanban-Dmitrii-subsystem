export async function fetchDocsList() {
  const response = await fetch('/admin/api/docs/list');
  return response.json();
}
