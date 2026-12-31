/**
 * 超星签到接口地址
 *
 * 手机端接口存在两个等价入口：
 * - mobilelearn.chaoxing.com：原始域名
 * - data-xxt.aichaoxing.com：加速/备用域名
 * 新版 preSign 优先 data-xxt，网络异常或 404 时回退 mobilelearn。
 */
const MOBILE = 'https://mobilelearn.chaoxing.com';
const DATA_XXT = 'https://data-xxt.aichaoxing.com';

export const API = {
	LOGIN: 'https://passport2.chaoxing.com/fanyalogin',
	USER_INFO: 'https://sso.chaoxing.com/apis/login/userLogin4Uname.do',
	ACCOUNT_MANAGE: 'https://passport2.chaoxing.com/mooc/accountManage',
	PHOTO: 'https://photo.chaoxing.com/p',
	COURSE_LIST: 'https://mooc1-api.chaoxing.com/mycourse/backclazzdata',
	COURSE_LIST_OLD: 'https://mooc1-1.chaoxing.com/visit/courselistdata',
	CLASS_NAME: 'https://mooc1-api.chaoxing.com/gas/clazz',
	TIMETABLE: 'https://kb.chaoxing.com/pc/curriculum/getMyLessons',
	ACTIVE_LIST: `${MOBILE}/v2/apis/active/student/activelist`,
	PPT_ACTIVE_INFO: `${MOBILE}/v2/apis/active/getPPTActiveInfo`,
	PRE_SIGN: `${DATA_XXT}/newsign/preSign`,
	PRE_SIGN_OLD: `${MOBILE}/sign/preStuSign`,
	PRE_SIGN_MOBILE: `${MOBILE}/newsign/preSign`,
	ANALYSIS: `${MOBILE}/pptSign/analysis`,
	ANALYSIS2: `${MOBILE}/pptSign/analysis2`,
	PPT_SIGN: `${MOBILE}/pptSign/stuSignajax`,
	CHAT_SIGN: `${MOBILE}/sign/stuSignajax`,
	SIGN_DETAIL: `${MOBILE}/newsign/signDetail`,
	CHECK_SIGN_CODE: `${MOBILE}/widget/sign/pcStuSignController/checkSignCode`,
	WEIXIN_PRE_SIGN: 'https://mobilewx.chaoxing.com/widget/weixin/sign/stuSignController/preSign',
	CAPTCHA_CONF: 'https://captcha.chaoxing.com/captcha/get/conf',
	CAPTCHA_IMAGE: 'https://captcha.chaoxing.com/captcha/get/verification/image',
	CAPTCHA_RESULT: 'https://captcha.chaoxing.com/captcha/check/verification/result',
	FACE_STORED: `${MOBILE}/v2/apis/sign/collectionfilephotoEnc`,
	FACE_RESULT: `${MOBILE}/pptSign/check-face-result`,
	FACE_IMAGE: 'https://p.cldisk.com/star4',
	PAN_TOKEN: 'https://pan-yz.chaoxing.com/api/token/uservalid',
	PAN_UPLOAD: 'https://pan-yz.chaoxing.com/upload',
	IM_TOKEN: 'https://a1-vip6.easemob.com/cx-dev/cxstudy/token',
	IM_GROUPS: 'https://a1-vip6.easemob.com/cx-dev/cxstudy/users',
	IM_ROAMING: 'https://a1-vip6.easecdn.com/cx-dev/cxstudy/users',
	/** 旧版 IM（已废弃，仅保留常量便于识别） */
	WEBIM: 'https://im.chaoxing.com/webim/me',
	/** 无课程群聊签到 */
	CHAT_PRE_SIGN: `${MOBILE}/sign/preStuSign`,
	CHAT_SIGN_OLD: `${MOBILE}/sign/stuSignajax`
} as const;

/** 手机端域名（使用 App UA 的域名集合） */
export const MOBILE_HOSTS = [
	'mobilelearn.chaoxing.com',
	'data-xxt.aichaoxing.com',
	'mobilewx.chaoxing.com',
	'pan-yz.chaoxing.com',
	'captcha.chaoxing.com',
	'p.cldisk.com',
	'a1-vip6.easemob.com',
	'a1-vip6.easecdn.com'
];

/** 签到提交/预签的 Referer：统一使用 mobilelearn 原始域名 */
export function originPreSignUrl(courseId: string, classId: string, activeId: string, uid: string): string {
	const query = new URLSearchParams({
		courseId: String(courseId || 0),
		classId: String(classId || 0),
		activePrimaryId: String(activeId),
		general: '1',
		sys: '1',
		ls: '1',
		appType: '15',
		uid: String(uid || ''),
		isTeacherViewOpen: '0'
	});
	return `${API.PRE_SIGN_MOBILE}?${query.toString()}`;
}
