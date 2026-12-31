const assert = require('node:assert/strict');
const test = require('node:test');
const [bank] = require('../honghueasystudy_desktop/packages/web/src/config/tikuadapter.json');

test('本地预设不使用远程题库或管理凭据', () => {
	assert.equal(bank.url, 'http://127.0.0.1:8060/adapter-service/search?use=local');
	assert.equal(bank.method, 'post');
	assert.deepEqual(bank.headers, { 'Content-Type': 'application/json' });
	assert.equal(bank.data.question, '${title}');
});

test('选项按行拆分，纯文本搜题不需要题型或选项', () => {
	const options = Function(bank.data.options.handler)();
	const type = Function(bank.data.type.handler)();
	assert.deepEqual(options({ options: ' 甲\r\n乙\n ' }), ['甲', '乙']);
	assert.deepEqual(options({}), []);
	assert.deepEqual(['single', 'multiple', 'completion', 'judgement'].map(t => type({ type: t })), [0, 1, 2, 3]);
	assert.equal(type({}), undefined);
});

test('保留多组候选，兼容仅有 answerText 和空结果的响应', () => {
	const parse = Function(bank.handler)();
	assert.deepEqual(parse({ question: '题', answer: { allAnswer: [['甲', '乙'], ['丙']] } }),
		[['题', '甲#乙'], ['题', '丙']]);
	assert.deepEqual(parse({ question: '题', answer: { allAnswer: [], answerText: '甲' } }), [['题', '甲']]);
	assert.deepEqual(parse({ answer: { allAnswer: [], answerText: '' } }), []);
	assert.deepEqual(parse(null), []);
});
