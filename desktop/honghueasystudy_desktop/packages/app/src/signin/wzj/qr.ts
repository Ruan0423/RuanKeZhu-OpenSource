export interface WzjsignQrHandlers {
	onQrUrl: (url: string) => void;
	onError: (err: Error) => void;
	onEnded: () => void;
}

interface WzjsignWebSocket {
	onopen: (() => void) | null;
	onmessage: ((event: { data: unknown }) => void) | null;
	onerror: ((event: unknown) => void) | null;
	onclose: ((event: unknown) => void) | null;
	send(data: string): void;
	close(code?: number, reason?: string): void;
}

type WzjsignWebSocketCtor = new (url: string) => WzjsignWebSocket;

const SERVER_URL = 'wss://www.teachermate.com.cn/faye';

function convertMessageData(data: unknown): string {
	if (typeof data === 'string') return data;
	if (data instanceof ArrayBuffer) {
		return Buffer.from(data).toString('utf8');
	}
	if (ArrayBuffer.isView(data)) {
		return Buffer.from(data.buffer, data.byteOffset, data.byteLength).toString('utf8');
	}
	if (data === null || data === undefined) return '';
	if (typeof data === 'object' && typeof (data as { toString?: unknown }).toString === 'function') {
		const text = String(data);
		if (text !== '[object Object]') return text;
	}
	return '';
}

function parseJson(text: string): unknown {
	try {
		return JSON.parse(text);
	} catch {
		return null;
	}
}

function textOf(value: unknown): string | null {
	if (typeof value === 'string') {
		const trimmed = value.trim();
		return trimmed ? trimmed : null;
	}
	if (typeof value === 'number' || typeof value === 'boolean') {
		return String(value);
	}
	return null;
}

export class WzjsignQrSubscriber {
	private idCounter = 1;
	private webSocket: WzjsignWebSocket | null = null;
	private heartbeatTimer: ReturnType<typeof setTimeout> | null = null;
	private clientId: string | null = null;
	private courseId = 0;
	private signId = 0;
	private timeoutMillis = 10000;
	private isClosed = false;
	private isErrorReported = false;
	private isQrReceived = false;
	private isEndNotified = false;
	private sessionId = 0;

	constructor(private handlers: WzjsignQrHandlers) {}

	start(courseId: number, signId: number): void {
		this.close();
		this.courseId = courseId;
		this.signId = signId;
		this.isClosed = false;
		this.isErrorReported = false;
		this.isQrReceived = false;
		this.isEndNotified = false;
		this.clientId = null;
		this.timeoutMillis = 10000;
		this.sessionId++;
		const currentSession = this.sessionId;

		const WebSocketCtor = (globalThis as unknown as { WebSocket?: WzjsignWebSocketCtor }).WebSocket;
		if (typeof WebSocketCtor !== 'function') {
			this.reportError(new Error('二维码订阅连接失败'));
			this.notifyEnded();
			return;
		}

		let socket: WzjsignWebSocket;
		try {
			socket = new WebSocketCtor(SERVER_URL);
		} catch {
			this.reportError(new Error('二维码订阅连接失败'));
			this.notifyEnded();
			return;
		}
		this.webSocket = socket;

		socket.onopen = () => {
			if (currentSession !== this.sessionId) return;
			socket.send(
				JSON.stringify({
					channel: '/meta/handshake',
					version: '1.0',
					supportedConnectionTypes: ['websocket'],
					id: String(this.idCounter++)
				})
			);
		};

		socket.onmessage = (event) => {
			if (currentSession !== this.sessionId) return;
			this.handleMessage(convertMessageData(event && event.data));
		};

		socket.onerror = () => {
			if (currentSession !== this.sessionId) return;
			this.clearHeartbeat();
			this.reportError(new Error('二维码订阅连接失败'));
			this.notifyEnded();
		};

		socket.onclose = () => {
			if (currentSession !== this.sessionId) return;
			this.clearHeartbeat();
			if (!this.isQrReceived) {
				this.reportError(new Error('二维码订阅已断开'));
			}
			this.notifyEnded();
		};
	}

	close(): void {
		this.isClosed = true;
		this.sessionId++;
		this.clearHeartbeat();
		const socket = this.webSocket;
		this.webSocket = null;
		this.clientId = null;
		if (socket) {
			socket.onopen = null;
			socket.onmessage = null;
			socket.onerror = null;
			socket.onclose = null;
			try {
				socket.close(1000);
			} catch {
				/* empty */
			}
		}
	}

	private handleMessage(text: string): void {
		if (!text) return;
		const parsed = parseJson(text);
		if (parsed === null) return;
		const elements = Array.isArray(parsed) ? parsed : [parsed];
		for (const element of elements) {
			if (!element || typeof element !== 'object' || Array.isArray(element)) continue;
			const obj = element as Record<string, any>;
			const data = obj.data && typeof obj.data === 'object' && !Array.isArray(obj.data) ? obj.data : null;
			const qrUrl = data ? textOf(data.qrUrl) : null;
			if (qrUrl) {
				this.isQrReceived = true;
				this.handlers.onQrUrl(qrUrl);
				continue;
			}
			const channel = textOf(obj.channel);
			const isSuccessful = obj.successful === true || String(obj.successful) === 'true';
			if (channel === '/meta/handshake' && isSuccessful) {
				this.clientId = textOf(obj.clientId);
				const advice = obj.advice && typeof obj.advice === 'object' ? obj.advice : null;
				const timeout = advice ? Number(advice.timeout) : NaN;
				this.timeoutMillis = Number.isFinite(timeout) ? Math.trunc(timeout) : 10000;
				this.sendConnect();
				this.sendSubscribe();
				this.startHeartbeat();
			} else if (channel === '/meta/handshake') {
				this.handleTerminalError(new Error('二维码订阅握手失败'));
				return;
			} else if (channel === '/meta/subscribe' && !isSuccessful) {
				this.handleTerminalError(new Error('二维码频道订阅失败'));
				return;
			}
		}
	}

	private sendConnect(): void {
		const clientId = this.clientId;
		if (!clientId || !this.webSocket) return;
		this.webSocket.send(
			JSON.stringify({
				channel: '/meta/connect',
				clientId,
				connectionType: 'websocket',
				id: String(this.idCounter++)
			})
		);
	}

	private sendSubscribe(): void {
		const clientId = this.clientId;
		if (!clientId || !this.webSocket) return;
		this.webSocket.send(
			JSON.stringify({
				channel: '/meta/subscribe',
				clientId,
				subscription: `/attendance/${this.courseId}/${this.signId}/qr`,
				id: String(this.idCounter++)
			})
		);
	}

	private startHeartbeat(): void {
		if (this.heartbeatTimer) return;
		const interval = Math.min(30000, Math.max(1000, Math.floor(this.timeoutMillis / 2)));
		const tick = () => {
			if (this.isClosed) {
				this.heartbeatTimer = null;
				return;
			}
			this.sendConnect();
			this.heartbeatTimer = setTimeout(tick, interval);
		};
		this.heartbeatTimer = setTimeout(tick, interval);
	}

	private clearHeartbeat(): void {
		if (this.heartbeatTimer) {
			clearTimeout(this.heartbeatTimer);
			this.heartbeatTimer = null;
		}
	}

	private reportError(err: Error): void {
		if (this.isClosed || this.isErrorReported || this.isQrReceived) return;
		this.isErrorReported = true;
		this.handlers.onError(err);
	}

	private handleTerminalError(err: Error): void {
		this.reportError(err);
		this.notifyEnded();
		this.clearHeartbeat();
		const socket = this.webSocket;
		this.webSocket = null;
		if (socket) {
			socket.onopen = null;
			socket.onmessage = null;
			socket.onerror = null;
			socket.onclose = null;
			try {
				socket.close(1000);
			} catch {
				/* empty */
			}
		}
	}

	private notifyEnded(): void {
		if (this.isClosed || this.isEndNotified) return;
		this.isEndNotified = true;
		this.handlers.onEnded();
	}
}
