export function errorText(e: any): string {
	if (!e) return '操作失败';
	if (typeof e === 'string') return e;
	if (e instanceof Error) return e.message || String(e);
	if (typeof e.message === 'string') return e.message;
	return String(e);
}
