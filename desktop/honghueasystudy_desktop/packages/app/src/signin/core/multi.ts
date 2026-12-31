/**
 * 多账号顺序执行
 *
 * 严格串行，账号之间保留间隔，避免并发触发风控；
 * 某个账号需要人工处理时中止后续账号。
 */
/** 多账号代签时不能跨账号共享的字段 */
const ACCOUNT_SPECIFIC_KEYS = ['captchaValidate', 'faceObjectId', 'facePath', 'name'] as const;

/**
 * 提取可共享的活动级参数
 *
 * 验证码 validate、人脸 objectId/照片、姓名都是单账号状态，
 * 传给其他账号会提交无效凭证。
 */
export function sharedSignOptions<T extends Record<string, any>>(options: T): T {
	const copy = { ...options };
	for (const key of ACCOUNT_SPECIFIC_KEYS) delete (copy as any)[key];
	return copy;
}

export async function runAccountsSerially<T, R>(
	items: T[],
	worker: (item: T, index: number) => Promise<R>,
	options: {
		gapMs?: number;
		/** 返回 true 时中止后续账号 */
		shouldAbort?: (result: R) => boolean;
		/** 每次完成后回调，便于汇总结果 */
		onResult?: (item: T, result: R, index: number) => void;
	} = {}
): Promise<R[]> {
	const gapMs = options.gapMs === undefined ? 200 : options.gapMs;
	const results: R[] = [];
	for (let i = 0; i < items.length; i++) {
		const result = await worker(items[i], i);
		results.push(result);
		options.onResult?.(items[i], result, i);
		if (i < items.length - 1) {
			if (options.shouldAbort?.(result)) break;
			if (gapMs > 0) await new Promise((resolve) => setTimeout(resolve, gapMs));
		}
	}
	return results;
}
