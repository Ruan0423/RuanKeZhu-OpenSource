/**
 * 超星签到核心类型
 *
 * 与渲染进程、主进程解耦，可被自动化脚本（worker）直接复用。
 */

/** 学校/单位列表项 */
export interface FidItem {
	/** 单位 id，签到请求里的 fid 取自这里 */
	fid: string;
	/** 单位名称 */
	name: string;
}

/**
 * 登录后获得的基础 Cookie
 *
 * `jar` 保存服务端下发的完整 Cookie 集合；`fid/uf/_d/_uid/vc3` 是为了兼容旧调用方
 * 保留的快捷字段，序列化时优先使用 `jar`，并在按域名过滤后发送。
 */
export interface ChaoxingCookies {
	fid?: string;
	pid?: string;
	refer?: string;
	_blank?: string | boolean;
	t?: string | boolean;
	/** 登录凭证 */
	vc3: string;
	/** 用户 id（Cookie 值，可能与人信息接口返回的 puid 不同） */
	_uid: string;
	/** 设备标识 */
	_d: string;
	uf: string;
	lv?: string;
	/** 真实姓名（登录后补充，不参与 Cookie 序列化） */
	name?: string;

	// ------------------------------------------------------------ 身份
	/** userLogin4Uname.do 返回的 puid，签到请求统一使用该值 */
	puid?: string;
	/** userLogin4Uname.do 返回的 uid（IM 用户名） */
	uid?: string;
	/** 用户选择的学校 fid；签到提交使用该值 */
	configuredFid?: string;
	/** 学校列表 */
	fidList?: FidItem[];
	/** 设备信息密文，可解出 cid/sc，人脸 signToken 依赖 */
	clientId?: string;
	/** IM 账号信息 */
	imAccount?: { username?: string; password?: string };
	/** IM 密码密文（登录用户信息接口下发） */
	imEncryptedPassword?: string;
	/** 身份信息是否完整（拿不到 userLogin4Uname.do 时为 false） */
	identityComplete?: boolean;

	// ------------------------------------------------------------ 设备
	/** 每个账号独立、可重置的设备码 */
	deviceCode?: string;
	/** 32 位无横线 UUID，嵌入 UA */
	uniqueId?: string;
	/** 机型，UA 的 (device:...) 段 */
	deviceModel?: string;
	/** 按账号稳定的完整 App UA */
	ua?: string;
	/** UA 是否由用户手动指定（true 时改机型不自动覆盖） */
	uaCustom?: boolean;
	/** 客户端包名 */
	packageName?: string;

	/** 完整 Cookie 集合（name -> value） */
	jar?: Record<string, string>;
}

export interface Course {
	courseId: string;
	classId: string;
	/** 课程名（新版 JSON 接口返回） */
	courseName?: string;
	/** 班级名（新版 JSON 接口返回） */
	className?: string;
	teacher?: string;
	school?: string;
}

/** 检测到的有效签到活动 */
export interface SigninActivity {
	activeId: string;
	name: string;
	courseId: string;
	classId: string;
	/** 0 普通/拍照 2 二维码 3 手势 4 位置 5 签到码 */
	otherId: number;
	/** 是否拍照签到（otherId=0 时有效） */
	ifphoto?: number;
	/** 群聊消息来源（无课程的群聊签到） */
	chatId?: string;
	/** 群聊消息里的签到类型名（gesture/location/password/photo/qrcode） */
	atypeName?: string;
	/** getPPTActiveInfo 的原始返回 */
	info?: any;
	/** 签到类型中文名 */
	typeName?: string;
	/** 活动列表响应顶层的 ext，新版 preSign 表单体需要 */
	ext?: string;
	/** 活动开始/结束时间（毫秒） */
	startTime?: number;
	endTime?: number;
	/** 用户参与状态 */
	userStatus?: number;
	/** 是否已查看 */
	isLook?: boolean;
	activeType?: number;
	/** 本地台账里已有该活动的成功签到记录 */
	signed?: boolean;
	/** 已签到时间（毫秒时间戳） */
	signedTime?: number;
	/** 已签到的结果文案 */
	signedMessage?: string;
}

export type SigninType = 'general' | 'gesture' | 'photo' | 'location' | 'qr' | 'code';

export interface AddressItem {
	lon: string;
	lat: string;
	address: string;
	altitude?: string;
}

/** 签到失败/中间状态分类 */
export type SigninOutcome =
	| 'success'
	| 'already'
	| 'late'
	| 'expired'
	| 'no-permission'
	| 'session-expired'
	| 'need-qrcode'
	| 'need-captcha'
	| 'need-face'
	| 'face-failed'
	| 'location-out-of-range'
	| 'device-duplicated'
	| 'failed';

export interface SigninResult {
	ok: boolean;
	/** 面向用户的结果文案 */
	message: string;
	/**
	 * 服务端认为此前已经签过
	 *
	 * 这种情况不会重复计入签到，但目标已达成，调用方应按「已签到」处理。
	 */
	already?: boolean;
	/** 结果分类，便于上层决定是否重试/提示 */
	outcome?: SigninOutcome;
	/** 需要验证码时，返回本次活动的上下文（验证码通过后带 validate 重试） */
	needCaptcha?: boolean;
	/** 需要人脸时，提示用户选择/上传照片 */
	needFace?: boolean;
	/** 服务端要求提交二维码 enc */
	needQrcode?: boolean;
	/** 人脸/验证码一次性凭证 */
	enc2?: string;
	/** 服务端返回的原始文本 */
	raw?: string;
}

/** 自动监听配置（持久化到账号） */
export interface SigninAccountConfig {
	/** 轮询间隔（秒） */
	interval: number;
	/** 监听时长（分钟），0 表示不限 */
	duration: number;
	/** 位置签到坐标 */
	address: AddressItem;
	/** 位置签到多地址尝试 */
	presetAddress: AddressItem[];
	/** 拍照签到图片路径 */
	photoPath: string;
	/** 拍照签到模式：click=直接点击签到，image=上传图片签到 */
	photoMode?: 'click' | 'image';
	/** 二维码签到 enc（手动填写或扫码结果） */
	qrcodeEnc: string;
	/** 签到码（密码签到）；自动签到仅在预存了签到码时执行 */
	signCode?: string;
	/** 手势图案（一般自动从微信页获取，这里作为兜底） */
	gestureCode?: string;
	/** 检测到签到活动后延迟多少秒再签 */
	delay: number;
	/** 是否启用 IM 实时监听 */
	im: boolean;
	/** 自动签到开关，关闭时只检测不签到，手动签到不受影响 */
	autoSign: boolean;
	/** 是否对需要验证码的活动启用自动识别（未启用时回退人工滑块） */
	captchaAuto?: boolean;
	/** 是否使用已存人脸完成人脸签到 */
	useStoredFace?: boolean;
	/** 已上传到学习通云盘的人脸照片 objectId（最多 5 张，签到时随机选用） */
	faceObjectIds?: string[];
	/** 多账号代签：勾选顺序 */
	multiSign?: boolean;
}

/** 签到日志 */
export interface SigninLog {
	id: string;
	accountId: string;
	time: number;
	/** info / success / warn / error */
	level: 'info' | 'success' | 'warn' | 'error';
	message: string;
}

/** 账号视图（渲染进程可见，不含密码） */
export interface SigninAccountView {
	id: string;
	phone: string;
	name: string;
	cookies: ChaoxingCookies;
	createTime: number;
	lastCheckTime: number;
	lastSignTime: number;
	lastResult: string;
	config: SigninAccountConfig;
	/** 运行时状态：是否监听中 */
	monitoring: boolean;
	/** 运行时状态：是否正在检测 */
	checking: boolean;
	/** IM 连接状态 */
	imStatus: 'off' | 'connecting' | 'opened' | 'failed';
}
