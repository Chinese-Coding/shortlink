import { useEffect, useState } from "react";
import { adminApi } from "../../api/admin";

/** 与后端 short-link.mail-verify.resend-interval-seconds 默认值一致 */
const RESEND_INTERVAL_SECONDS = 60;
const MAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/** 与后端 MailAddressUtil.normalize 一致：去空白、转小写 */
export function normalizeMail(mail: string | null | undefined) {
  return (mail ?? "").trim().toLowerCase();
}

/**
 * 邮箱验证码：查询后端是否开启邮箱验证，发送验证码并倒计时。注册页和个人设置页共用
 */
export function useMailCode() {
  // 接口失败时按不要求处理，真正的校验在后端
  const [mailVerifyRequired, setMailVerifyRequired] = useState(false);
  const [sending, setSending] = useState(false);
  const [countdown, setCountdown] = useState(0);

  useEffect(() => {
    adminApi
      .getRegisterOptions()
      .then((options) => setMailVerifyRequired(options.mailVerifyRequired))
      .catch(() => setMailVerifyRequired(false));
  }, []);

  useEffect(() => {
    if (countdown <= 0) return;
    const timer = window.setTimeout(() => setCountdown((value) => value - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [countdown]);

  /** 发送验证码，失败时抛出带提示信息的 Error */
  async function send(mail: string) {
    const trimmed = mail.trim();
    if (!MAIL_PATTERN.test(trimmed)) {
      throw new Error("请输入正确的邮箱");
    }
    setSending(true);
    try {
      await adminApi.sendMailCode(trimmed);
      setCountdown(RESEND_INTERVAL_SECONDS);
    } finally {
      setSending(false);
    }
  }

  const buttonLabel = countdown > 0 ? `${countdown} 秒后重发` : sending ? "发送中" : "发送验证码";

  return { mailVerifyRequired, sending, countdown, send, buttonLabel, canSend: !sending && countdown <= 0 };
}
