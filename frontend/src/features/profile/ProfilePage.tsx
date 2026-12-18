import { useMutation } from "@tanstack/react-query";
import { FormEvent, useEffect, useState } from "react";
import { adminApi } from "../../api/admin";
import { Button } from "../../components/ui/Button";
import { Card, CardContent, CardHeader, CardTitle } from "../../components/ui/Card";
import { Field } from "../../components/ui/Field";
import { Input } from "../../components/ui/Input";
import { useToast } from "../../components/ui/Toast";
import { useAuth } from "../../store/auth";
import { normalizeMail, useMailCode } from "../auth/useMailCode";

export function ProfilePage() {
  const { user, username, refreshUser } = useAuth();
  const { notify } = useToast();
  const [form, setForm] = useState({
    username: username ?? "",
    password: "",
    realName: "",
    phone: "",
    mail: "",
    code: "",
  });
  const mailCode = useMailCode();
  // 开启邮箱验证且邮箱改成了别的地址时，需要向新邮箱发验证码
  const mailChanged = form.mail.trim() !== "" && normalizeMail(form.mail) !== normalizeMail(user?.mail);
  const needMailCode = mailCode.mailVerifyRequired && mailChanged;

  useEffect(() => {
    if (user) {
      setForm((current) => ({
        ...current,
        username: user.username,
        realName: user.realName ?? "",
        phone: user.phone ?? "",
        mail: user.mail ?? "",
      }));
    }
  }, [user]);

  const updateMutation = useMutation({
    meta: { silentError: true },
    mutationFn: () =>
      adminApi.updateUser({
        username: form.username,
        password: form.password || undefined,
        realName: form.realName.trim() || undefined,
        phone: form.phone.includes("*") ? undefined : form.phone.trim() || undefined,
        mail: form.mail.trim() || undefined,
        code: needMailCode ? form.code.trim() : undefined,
      }),
    onSuccess: async () => {
      await refreshUser();
      setForm((current) => ({ ...current, password: "", code: "" }));
      notify("资料已更新", "success");
    },
  });

  function update(field: keyof typeof form, value: string) {
    setForm((current) => ({ ...current, [field]: value }));
  }

  async function sendCode() {
    try {
      await mailCode.send(form.mail);
      notify("验证码已发送到新邮箱，请查收", "success");
    } catch (err) {
      notify(err instanceof Error ? err.message : "验证码发送失败", "error");
    }
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    if (needMailCode && !form.code.trim()) {
      notify("修改邮箱需要先获取并填写新邮箱收到的验证码", "error");
      return;
    }
    updateMutation.mutate();
  }

  return (
    <div className="mx-auto max-w-3xl">
      <Card>
        <CardHeader>
          <CardTitle>个人设置</CardTitle>
        </CardHeader>
        <CardContent>
          <form className="grid gap-4" onSubmit={submit}>
            <Field label="用户名">
              <Input value={form.username} disabled />
            </Field>
            <Field label="新密码">
              <Input
                type="password"
                value={form.password}
                onChange={(event) => update("password", event.target.value)}
              />
            </Field>
            <div className="grid gap-4 md:grid-cols-2">
              <Field label="真实姓名">
                <Input value={form.realName} onChange={(event) => update("realName", event.target.value)} />
              </Field>
              <Field label="手机号">
                <Input value={form.phone} onChange={(event) => update("phone", event.target.value)} />
              </Field>
            </div>
            <Field label="邮箱">
              <Input type="email" value={form.mail} onChange={(event) => update("mail", event.target.value)} />
            </Field>
            {needMailCode ? (
              <Field label="新邮箱验证码">
                <div className="flex gap-2">
                  <Input
                    value={form.code}
                    inputMode="numeric"
                    maxLength={6}
                    autoComplete="one-time-code"
                    onChange={(event) => update("code", event.target.value.replace(/\D/g, ""))}
                  />
                  <Button variant="secondary" className="shrink-0" disabled={!mailCode.canSend} onClick={sendCode}>
                    {mailCode.buttonLabel}
                  </Button>
                </div>
              </Field>
            ) : null}
            {updateMutation.error ? (
              <p className="text-sm text-red-600">
                {updateMutation.error instanceof Error ? updateMutation.error.message : "更新失败"}
              </p>
            ) : null}
            <div>
              <Button type="submit" disabled={updateMutation.isPending}>
                保存
              </Button>
            </div>
          </form>
        </CardContent>
      </Card>
    </div>
  );
}
