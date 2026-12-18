function currentProtocol() {
  return typeof window !== "undefined" && window.location.protocol === "https:" ? "https:" : "http:";
}

/** 补全协议：后端列表接口返回的短链接不带协议时，沿用当前页面的协议（部署了 HTTPS 就是 https） */
export function toAbsoluteShortUrl(shortUrl: string, pageProtocol: string = currentProtocol()) {
  if (/^https?:\/\//i.test(shortUrl)) return shortUrl;
  return `${pageProtocol}//${shortUrl}`;
}
