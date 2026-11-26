package com.offerpilot.server.service;

import com.offerpilot.common.exception.BaseException;
import com.offerpilot.common.utils.JobUrlFetchUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JobUrlFetchUtilTest {

    @Test
    void extractFirstHttpUrlHandlesShareTextAndTrailingPunctuation() {
        String shareText = "【飞书招聘】诚聘 Java 后端开发工程师，快来投递吧：https://jobs.feishu.cn/index/position/12345/detail）。";
        assertEquals(
                "https://jobs.feishu.cn/index/position/12345/detail",
                JobUrlFetchUtil.extractFirstHttpUrl(shareText)
        );
        assertTrue(JobUrlFetchUtil.looksLikeUrlInput(shareText));
    }

    @Test
    void validatePublicHttpUrlBlocksLocalhostAndLoopback() {
        assertThrows(BaseException.class, () -> JobUrlFetchUtil.validatePublicHttpUrl("http://localhost:8080/admin"));
        assertThrows(BaseException.class, () -> JobUrlFetchUtil.validatePublicHttpUrl("http://127.0.0.1:9999/api"));
        assertThrows(BaseException.class, () -> JobUrlFetchUtil.validatePublicHttpUrl("ftp://example.com/job"));
    }

    @Test
    void cleanHtmlExtractsStructuredJobTextAndDetectsAntiBot() {
        String html = """
                <html>
                  <head>
                    <title>高级 Java 开发工程师 - 字节跳动招聘</title>
                    <meta name="description" content="岗位职责：负责核心支付系统高并发架构设计与研发；任职要求：本科及以上学历，熟悉 Spring Boot、MySQL、Redis。" />
                    <script>console.log('noise');</script>
                  </head>
                  <body>
                    <div>职位描述：1. 参与分布式微服务架构演进；2. 具备3年以上后端经验，熟悉高并发调优，薪资 25-45K。</div>
                  </body>
                </html>
                """;
        String cleaned = JobUrlFetchUtil.cleanHtmlToStructuredText(html);
        assertTrue(cleaned.contains("高级 Java 开发工程师"));
        assertFalse(cleaned.contains("console.log"));
        assertTrue(JobUrlFetchUtil.isMeaningfulJobText(cleaned));

        String antiBotHtml = "<html><title>安全验证 - BOSS直聘</title><body>正在加载安全验证，请按住滑块，拖动到最右边</body></html>";
        String cleanedAntiBot = JobUrlFetchUtil.cleanHtmlToStructuredText(antiBotHtml);
        assertTrue(JobUrlFetchUtil.containsAntiBotSignal(cleanedAntiBot));
        assertFalse(JobUrlFetchUtil.isMeaningfulJobText(cleanedAntiBot));
    }
}
