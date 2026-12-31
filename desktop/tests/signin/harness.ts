/**
 * 签到能力验收测试台
 *
 * 通过 axios 自定义 adapter 拦截所有请求，模拟学习通服务端；
 * 每个请求的 URL、query、表单、请求头、Cookie 都会被记录下来，
 * 供逐能力与 faker 文档对照。
 */
import axios from 'axios';

export interface RecordedRequest {
	method: string;
	url: string;
	host: string;
	pathname: string;
	query: Record<string, string>;
	headers: Record<string, string>;
	body: string;
	form: Record<string, string>;
	cookies: Record<string, string>;
	/** 调用方设置的最大重定向次数（0 表示不跟随） */
	maxRedirects: number;
}

export interface MockReply {
	status?: number;
	data?: string | Buffer;
	headers?: Record<string, string>;
}

type Handler = (req: RecordedRequest) => MockReply | Promise<MockReply>;

interface Route {
	path: string;
	method?: string;
	handler: Handler;
}

function parseForm(text: string): Record<string, string> {
	const result: Record<string, string> = {};
	if (!text) return result;
	const search = new URLSearchParams(text);
	for (const [key, value] of search.entries()) result[key] = value;
	return result;
}

function parseCookies(header: string): Record<string, string> {
	const result: Record<string, string> = {};
	if (!header) return result;
	for (const part of header.split(';')) {
		const index = part.indexOf('=');
		if (index <= 0) continue;
		result[part.slice(0, index).trim()] = part.slice(index + 1).trim();
	}
	return result;
}

export class MockChaoxing {
	requests: RecordedRequest[] = [];
	routes: Route[] = [];

	/** 安装 axios adapter */
	install(): void {
		axios.defaults.adapter = (async (config: any) => {
			const req = this.buildRequest(config);
			this.requests.push(req);
			const route = [...this.routes].reverse().find((item) => {
				const methodMatch = !item.method || item.method === req.method;
				// 精确后缀匹配，避免 /pptSign/analysis 命中 /pptSign/analysis2
				const pathMatch = req.pathname === item.path || req.pathname.endsWith(item.path);
				return methodMatch && pathMatch;
			});
			const reply = route ? await route.handler(req) : { status: 404, data: '' };
			return {
				data: reply.data === undefined ? '' : reply.data,
				status: reply.status === undefined ? 200 : reply.status,
				statusText: '',
				headers: reply.headers || {},
				config,
				request: {}
			};
		}) as any;
	}

	reset(): void {
		this.requests = [];
		this.routes = [];
	}

	on(path: string, handler: Handler, method?: string): this {
		this.routes.push({ path, method, handler });
		return this;
	}

	onGet(path: string, handler: Handler): this {
		return this.on(path, handler, 'GET');
	}

	onPost(path: string, handler: Handler): this {
		return this.on(path, handler, 'POST');
	}

	/** 所有请求 */
	all(): RecordedRequest[] {
		return this.requests.slice();
	}

	/** 按路径筛选 */
	find(path: string, method?: string): RecordedRequest[] {
		return this.requests.filter(
			(req) => (req.pathname === path || req.pathname.endsWith(path)) && (!method || req.method === method)
		);
	}

	last(path: string, method?: string): RecordedRequest | undefined {
		const list = this.find(path, method);
		return list[list.length - 1];
	}

	count(path: string, method?: string): number {
		return this.find(path, method).length;
	}

	private buildRequest(config: any): RecordedRequest {
		let url = String(config.url || '');
		// axios 的 params 在 adapter 前尚未拼到 URL，这里手动合并
		if (config.params && typeof config.params === 'object') {
			const search = new URLSearchParams();
			for (const [key, value] of Object.entries(config.params)) {
				if (value === undefined || value === null) continue;
				search.append(key, String(value));
			}
			url += (url.includes('?') ? '&' : '?') + search.toString();
		}
		const parsed = new URL(url);
		const headers: Record<string, string> = {};
		const rawHeaders = config.headers || {};
		for (const [key, value] of Object.entries(rawHeaders)) {
			headers[key.toLowerCase()] = String(value);
		}
		let body = '';
		if (typeof config.data === 'string') body = config.data;
		else if (Buffer.isBuffer(config.data)) body = config.data.toString('utf8');
		else if (config.data !== undefined && config.data !== null) body = JSON.stringify(config.data);

		const contentType = headers['content-type'] || '';
		const form = contentType.includes('x-www-form-urlencoded') ? parseForm(body) : {};

		return {
			method: String(config.method || 'GET').toUpperCase(),
			url,
			host: parsed.hostname,
			pathname: parsed.pathname,
			query: Object.fromEntries(parsed.searchParams.entries()),
			headers,
			body,
			form,
			cookies: parseCookies(headers.cookie || ''),
			maxRedirects: Number(config.maxRedirects === undefined ? 5 : config.maxRedirects)
		};
	}
}

/** 简易断言（带能力编号） */
export class Acceptance {
	passed = 0;
	failed = 0;
	failures: string[] = [];
	current = '';

	start(name: string): void {
		this.current = name;
	}

	ok(condition: any, message: string): void {
		if (condition) {
			this.passed += 1;
		} else {
			this.failed += 1;
			const text = `[${this.current}] ${message}`;
			this.failures.push(text);
			console.error(`  ✗ ${text}`);
		}
	}

	eq(actual: any, expected: any, message: string): void {
		this.ok(actual === expected, `${message}（期望 ${JSON.stringify(expected)}，实际 ${JSON.stringify(actual)}）`);
	}

	contains(text: string, part: string, message: string): void {
		this.ok(String(text).includes(part), `${message}（未找到 ${part}）`);
	}

	summary(): boolean {
		console.log(`\n验收结果：${this.passed} 通过，${this.failed} 失败`);
		if (this.failures.length) {
			console.log('失败项：');
			for (const item of this.failures) console.log(`  - ${item}`);
		}
		return this.failed === 0;
	}
}
