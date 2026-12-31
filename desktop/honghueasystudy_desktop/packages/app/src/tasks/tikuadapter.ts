import axios from 'axios';

export async function testLocalTiku() {
	try {
		const { data } = await axios.post(
			'http://127.0.0.1:8060/adapter-service/search?use=local',
			{ question: '如安课助连接测试：1+1等于多少？', options: ['1', '2'], type: 0 },
			{ timeout: 5000, maxRedirects: 0, proxy: false, maxContentLength: 1024 * 1024 }
		);
		return Array.isArray(data?.answer?.allAnswer) || typeof data?.answer?.answerText === 'string'
			? 'connected'
			: 'invalid';
	} catch {
		return 'unreachable';
	}
}
