package com.offerpilot.common.utils;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HtmlUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.offerpilot.common.exception.BaseException;

import java.net.InetAddress;
import java.net.URI;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 岗位链接正文抓取工具（双通道：直连 HTML 结构化清洗 + Jina Reader 云端无头渲染兜底 + SSRF/反爬识别）
 */
public class JobUrlFetchUtil {

    private static final Pattern URL_PATTERN = Pattern.compile("(https?://[^\\s\"'<>\\u3000]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE_PATTERN = Pattern.compile("<title[^>]*>([\\s\\S]*?)</title>", Pattern.CASE_INSENSITIVE);
    private static final Pattern META_DESC_PATTERN = Pattern.compile(
            "<meta[^>]+(?:name|property)=[\"'](?:description|og:description|og:title)[\"'][^>]+content=[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern LD_JSON_PATTERN = Pattern.compile(
            "<script[^>]+type=[\"']application/ld\\+json[\"'][^>]*>([\\s\\S]*?)</script>",
            Pattern.CASE_INSENSITIVE
    );

    private static final List<String> ANTI_BOT_KEYWORDS = List.of(
            "正在加载安全验证",
            "请完成安全验证",
            "滑动验证页面",
            "请按住滑块，拖动到最右边",
            "异常访问验证",
            "安全验证 - BOSS直聘",
            "Enable JavaScript and cookies to continue",
            "Attention Required! | Cloudflare",
            "Verifying you are human"
    );

    private static final List<String> JD_SIGNAL_KEYWORDS = List.of(
            "岗位", "职位", "职责", "要求", "任职", "熟悉", "精通", "经验", "学历", "本科", "薪资",
            "Responsibilities", "Requirements", "Qualifications", "Job Description"
    );

    private static final String BROWSER_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";

    /**
     * 判断输入文本是否为纯 URL 或包含 URL 的短分享口令
     */
    public static boolean looksLikeUrlInput(String text) {
        if (StrUtil.isBlank(text)) return false;
        String trimmed = text.trim();
        String url = extractFirstHttpUrl(trimmed);
        if (url == null) return false;
        String remainder = trimmed.replace(url, "").trim();
        // 纯链接或附带简短分享语（小于 100 字且不含大段换行）
        return remainder.length() < 100 && !JD_SIGNAL_KEYWORDS.stream().filter(remainder::contains).skip(2).findAny().isPresent();
    }

    /**
     * 从输入字符串中提取第一个 http/https URL
     */
    public static String extractFirstHttpUrl(String input) {
        if (StrUtil.isBlank(input)) return null;
        Matcher matcher = URL_PATTERN.matcher(input.trim());
        if (!matcher.find()) {
            return null;
        }
        String rawUrl = matcher.group(1);
        // 去除末尾可能粘连的中文标点或括号
        while (!rawUrl.isEmpty() && "，。！？；：、）》】]'\"),.!?;:".indexOf(rawUrl.charAt(rawUrl.length() - 1)) >= 0) {
            rawUrl = rawUrl.substring(0, rawUrl.length() - 1);
        }
        return rawUrl;
    }

    /**
     * 校验 URL 是否为合法的公网 HTTP/HTTPS 地址（防止 SSRF 内网探测）
     */
    public static void validatePublicHttpUrl(String urlStr) {
        if (StrUtil.isBlank(urlStr)) {
            throw new BaseException("请输入有效的岗位链接（以 http:// 或 https:// 开头）");
        }
        URI uri;
        try {
            uri = URI.create(urlStr.trim());
        } catch (Exception e) {
            throw new BaseException("岗位链接格式不合法: " + urlStr);
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            throw new BaseException("仅支持 http:// 或 https:// 协议的岗位链接");
        }
        String host = uri.getHost();
        if (StrUtil.isBlank(host)) {
            throw new BaseException("岗位链接缺少有效域名");
        }
        String lowerHost = host.toLowerCase();
        if ("localhost".equals(lowerHost) || lowerHost.endsWith(".local") || lowerHost.endsWith(".internal")) {
            throw new BaseException("禁止访问本地或内网地址");
        }
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress addr : addresses) {
                if (addr.isLoopbackAddress()
                        || addr.isAnyLocalAddress()
                        || addr.isLinkLocalAddress()
                        || addr.isSiteLocalAddress()
                        || addr.isMulticastAddress()) {
                    throw new BaseException("安全策略拦截：禁止抓取内网或私有 IP 地址");
                }
            }
        } catch (BaseException be) {
            throw be;
        } catch (Exception e) {
            throw new BaseException("无法解析该链接的域名 (" + host + ")，请检查链接是否正确");
        }
    }

    /**
     * 抓取岗位网页正文（优先直连 HTML 清洗，若为 SPA 空壳或动态页则自动回退 Jina Reader 云端渲染）
     */
    public static String fetchJobPageContent(String rawInput) {
        String targetUrl = extractFirstHttpUrl(rawInput);
        if (StrUtil.isBlank(targetUrl)) {
            throw new BaseException("未检测到有效的 http/https 岗位链接，请检查输入内容");
        }
        validatePublicHttpUrl(targetUrl);

        String shareHint = rawInput.replace(targetUrl, "").trim();

        // 通道 1：直连抓取 HTML 并提取结构化文本
        String directText = tryFetchDirectHtml(targetUrl);

        // 若直连文本有效且未命中反爬且包含足够正文，直接使用
        if (isMeaningfulJobText(directText)) {
            return formatFinalSnapshot(targetUrl, shareHint, directText);
        }

        // 通道 2：通过 Jina Reader (https://r.jina.ai/<url>) 云端无头渲染提取 SPA 页面正文
        String renderedText = tryFetchViaJinaReader(targetUrl);
        if (isMeaningfulJobText(renderedText)) {
            return formatFinalSnapshot(targetUrl, shareHint, renderedText);
        }

        // 合并最佳结果进行诊断
        String bestCandidate = StrUtil.length(renderedText) > StrUtil.length(directText) ? renderedText : directText;
        if (containsAntiBotSignal(bestCandidate)) {
            throw new BaseException("该招聘平台（" + URI.create(targetUrl).getHost() + "）启用了强制安全验证/登录拦截，无法自动抓取正文。请直接复制页面文字到「粘贴文本」或使用「上传截图」解析（本次未消耗您的 AI 额度）");
        }

        throw new BaseException("未能从该链接提取到有效的岗位要求正文（可能是需要登录或纯动态加密页面）。建议直接复制页面文字到「粘贴文本」或上传截图解析（本次未消耗您的 AI 额度）");
    }

    private static String tryFetchDirectHtml(String targetUrl) {
        try {
            HttpResponse response = HttpRequest.get(targetUrl)
                    .header("User-Agent", BROWSER_UA)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    .setFollowRedirects(true)
                    .timeout(10000)
                    .execute();
            if (response.getStatus() >= 400) {
                return "";
            }
            String html = response.body();
            return cleanHtmlToStructuredText(html);
        } catch (Exception e) {
            return "";
        }
    }

    private static String tryFetchViaJinaReader(String targetUrl) {
        try {
            String jinaUrl = "https://r.jina.ai/" + targetUrl;
            HttpResponse response = HttpRequest.get(jinaUrl)
                    .header("User-Agent", BROWSER_UA)
                    .header("Accept", "text/plain, text/markdown;q=0.9, */*;q=0.8")
                    .header("X-Return-Format", "text")
                    .timeout(15000)
                    .execute();
            if (response.getStatus() >= 400) {
                return "";
            }
            String body = response.body();
            if (StrUtil.isBlank(body)) return "";
            return normalizeWhitespace(body);
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 将原始 HTML 清洗为包含标题、Meta 描述、JSON-LD 及正文的纯文本
     */
    public static String cleanHtmlToStructuredText(String html) {
        if (StrUtil.isBlank(html)) return "";
        StringBuilder sb = new StringBuilder();

        // 1. 提取 <title>
        Matcher titleMatcher = TITLE_PATTERN.matcher(html);
        if (titleMatcher.find()) {
            String title = HtmlUtil.unescape(HtmlUtil.cleanHtmlTag(titleMatcher.group(1))).trim();
            if (StrUtil.isNotBlank(title)) {
                sb.append("网页标题: ").append(title).append("\n");
            }
        }

        // 2. 提取 <meta description / og:description>
        Matcher metaMatcher = META_DESC_PATTERN.matcher(html);
        while (metaMatcher.find()) {
            String metaContent = HtmlUtil.unescape(metaMatcher.group(1)).trim();
            if (StrUtil.isNotBlank(metaContent)) {
                sb.append("页面摘要: ").append(metaContent).append("\n");
            }
        }

        // 3. 提取 JSON-LD 结构化招聘信息
        Matcher ldMatcher = LD_JSON_PATTERN.matcher(html);
        while (ldMatcher.find()) {
            String ldJson = ldMatcher.group(1).trim();
            if (ldJson.contains("JobPosting") || ldJson.contains("description") || ldJson.contains("title")) {
                sb.append("结构化数据: ").append(HtmlUtil.cleanHtmlTag(ldJson)).append("\n");
            }
        }

        // 4. 移除 script / style / svg / noscript / nav / footer 等噪音块
        String cleaned = html
                .replaceAll("(?is)<script[^>]*>[\\s\\S]*?</script>", " ")
                .replaceAll("(?is)<style[^>]*>[\\s\\S]*?</style>", " ")
                .replaceAll("(?is)<noscript[^>]*>[\\s\\S]*?</noscript>", " ")
                .replaceAll("(?is)<svg[^>]*>[\\s\\S]*?</svg>", " ")
                .replaceAll("(?is)<!--[\\s\\S]*?-->", " ")
                .replaceAll("(?i)</?(?:p|div|br|li|tr|h[1-6]|section|article)[^>]*>", "\n");

        String bodyText = HtmlUtil.unescape(HtmlUtil.cleanHtmlTag(cleaned));
        sb.append(normalizeWhitespace(bodyText));
        return sb.toString().trim();
    }

    public static boolean containsAntiBotSignal(String text) {
        if (StrUtil.isBlank(text)) return false;
        for (String kw : ANTI_BOT_KEYWORDS) {
            if (text.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isMeaningfulJobText(String text) {
        if (StrUtil.isBlank(text)) return false;
        if (containsAntiBotSignal(text)) return false;
        String trimmed = text.trim();
        if (trimmed.length() < 90) return false;
        long matchedSignals = JD_SIGNAL_KEYWORDS.stream().filter(trimmed::contains).count();
        return matchedSignals >= 2;
    }

    private static String formatFinalSnapshot(String url, String shareHint, String content) {
        StringBuilder out = new StringBuilder();
        out.append("来源链接: ").append(url).append("\n");
        if (StrUtil.isNotBlank(shareHint)) {
            out.append("分享附言: ").append(shareHint).append("\n");
        }
        out.append("---\n");
        String truncated = StrUtil.sub(content.trim(), 0, 7500);
        out.append(truncated);
        return out.toString();
    }

    private static String normalizeWhitespace(String input) {
        if (StrUtil.isBlank(input)) return "";
        String[] lines = input.split("\\r?\\n");
        StringBuilder sb = new StringBuilder();
        for (String line : lines) {
            String trimmed = line.replaceAll("[\\t\\x0B\\f\\r ]+", " ").trim();
            if (!trimmed.isEmpty()) {
                sb.append(trimmed).append("\n");
            }
        }
        return sb.toString().trim();
    }
}
