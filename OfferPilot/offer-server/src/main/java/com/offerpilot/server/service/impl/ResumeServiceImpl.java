package com.offerpilot.server.service.impl;

import cn.hutool.core.codec.Base64;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.offerpilot.common.exception.BaseException;
import com.offerpilot.common.utils.AiProxyUtil;
import com.offerpilot.common.utils.FileParseUtil;
import com.offerpilot.pojo.entity.Resume;
import com.offerpilot.pojo.entity.ResumeVersion;
import com.offerpilot.pojo.entity.JobInfo;
import com.offerpilot.pojo.vo.RevisionApplyVO;
import com.offerpilot.server.mapper.ResumeMapper;
import com.offerpilot.server.mapper.ResumeVersionMapper;
import com.offerpilot.server.service.ResumeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.InputStream;
import java.util.Objects;

@Service
public class ResumeServiceImpl extends ServiceImpl<ResumeMapper, Resume> implements ResumeService {

    @Autowired
    private AiProxyUtil aiProxyUtil;

    @Autowired
    private com.offerpilot.server.mapper.JobInfoMapper jobInfoMapper;

    @Autowired
    private ResumeVersionMapper resumeVersionMapper;

    @Autowired
    private com.offerpilot.server.service.PromptConfigService promptConfigService;

    @org.springframework.beans.factory.annotation.Value("${app.upload.resumes:./uploads/resumes/}")
    private String uploadDirPath;

    private static final java.util.concurrent.ConcurrentHashMap<String, java.util.Optional<String>> AVATAR_CACHE =
            new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public String uploadAndParse(MultipartFile file, Long userId) {
        String originalFilename = file.getOriginalFilename();
        if (StrUtil.isBlank(originalFilename)) {
            throw new BaseException("文件名为空");
        }

        String suffix = FileUtil.extName(originalFilename).toLowerCase();
        
        // 1. 本地存储文件
        File uploadDir = new File(uploadDirPath);
        if (!uploadDir.exists()) uploadDir.mkdirs();
        
        String savedFileName = IdUtil.fastSimpleUUID() + "." + suffix;
        File destFile = new File(uploadDir, savedFileName);
        
        try {
            file.transferTo(destFile);
        } catch (Exception e) {
            throw new BaseException("文件保存失败");
        }

        // 2. 提取文本内容
        String extractedText = "";
        String parsedJson = "";
        
        try {
            if ("pdf".equals(suffix)) {
                extractedText = FileParseUtil.extractTextFromPdf(FileUtil.getInputStream(destFile));
            } else if ("docx".equals(suffix)) {
                extractedText = FileParseUtil.extractTextFromDocx(FileUtil.getInputStream(destFile));
            } else if ("doc".equals(suffix)) {
                extractedText = FileParseUtil.extractTextFromDoc(FileUtil.getInputStream(destFile));
            } else if ("png".equals(suffix) || "jpg".equals(suffix) || "jpeg".equals(suffix)) {
                extractedText = FileParseUtil.extractTextFromImage(destFile);
            } else {
                throw new BaseException("不支持的文件格式: " + suffix);
            }
            
            if (StrUtil.isBlank(extractedText) || extractedText.trim().length() < 10) {
                throw new BaseException("未能从文件中提取到有效文本内容（可能是纯图片 PDF/DOCX），请检查文件。");
            }
            parsedJson = parseTextWithAi(extractedText);
        } catch (Exception e) {
            throw new BaseException("文件解析或大模型调用失败: " + e.getMessage());
        }

        // 3. 落库处理
        // 保存主表
        Resume resume = new Resume();
        resume.setUserId(userId);
        resume.setTitle("简历_" + FileUtil.mainName(originalFilename));
        resume.setOriginalFilePath(destFile.getAbsolutePath());
        this.save(resume);

        // 保存版本表
        ResumeVersion version = new ResumeVersion();
        version.setResumeId(resume.getId());
        version.setVersionNum(1);
        version.setParsedContent(parsedJson);
        resumeVersionMapper.insert(version);

        return parsedJson;
    }

    private static final String FULL_RESUME_SCHEMA_PROMPT =
            "你是一位资深猎头和简历解析专家。请将简历全部信息完整无遗漏地提取为结构化标准 JSON（输出纯 JSON，不要任何多余解释，原简历没有的字段设为空字符串或空数组，绝不删减原简历中的课程、项目细节、证书与自我评价）：\n" +
            "{\n" +
            "  \"姓名\": \"\", \"联系方式\": \"\", \"邮箱\": \"\", \"出生年月\": \"\", \"民族\": \"\", \"身高\": \"\", \"政治面貌\": \"\", \"毕业院校\": \"\", \"学历\": \"\", \"住址\": \"\", \"求职意向\": \"\",\n" +
            "  \"教育经历\": [{\"学校\": \"\", \"时间\": \"\", \"专业\": \"\", \"学历\": \"\", \"主修课程\": \"\", \"荣誉奖项\": \"\"}],\n" +
            "  \"工作经历\": [{\"公司\": \"\", \"时间\": \"\", \"职位\": \"\", \"描述\": \"\"}],\n" +
            "  \"项目经历\": [{\"项目名称\": \"\", \"时间\": \"\", \"项目类型\": \"\", \"角色\": \"\", \"项目简介\": \"\", \"项目描述\": \"\"}],\n" +
            "  \"技能栈\": [],\n" +
            "  \"技能证书\": [],\n" +
            "  \"自我评价\": \"\"\n" +
            "}";

    private String parseTextWithAi(String text) {
        String prompt = FULL_RESUME_SCHEMA_PROMPT + "\n\n简历文本如下:\n" + text;
        String res = aiProxyUtil.generateContent(prompt);
        return extractJsonFromAiResponse(res);
    }

    private String parseImageWithAi(String mimeType, String base64Data) {
        String res = aiProxyUtil.generateContentWithImage(FULL_RESUME_SCHEMA_PROMPT, mimeType, base64Data);
        return extractJsonFromAiResponse(res);
    }

    private String extractJsonFromAiResponse(String res) {
        if (StrUtil.isBlank(res)) return "{}";
        // 尝试用正则提取 ```json ... ``` 之间的内容
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("```(?:json)?\\s*([\\s\\S]*?)\\s*```").matcher(res);
        if (matcher.find()) {
            return matcher.group(1).trim();
        }
        // 如果没有代码块标记，尝试找到第一个 { 和最后一个 }
        int start = res.indexOf("{");
        int end = res.lastIndexOf("}");
        if (start != -1 && end != -1 && start <= end) {
            return res.substring(start, end + 1);
        }
        return res;
    }

    @Override
    public String generateRevisions(Long resumeId, Long jobId, Long userId) {
        // 校验原简历属主
        Resume resume = this.getById(resumeId);
        if (resume == null || !Objects.equals(resume.getUserId(), userId)) {
            throw new BaseException("原简历不存在或无权访问");
        }

        // 获取最新版本的简历 JSON
        ResumeVersion latestVersion = resumeVersionMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ResumeVersion>()
                        .eq(ResumeVersion::getResumeId, resumeId)
                        .orderByDesc(ResumeVersion::getVersionNum)
                        .last("LIMIT 1")
        );
        if (latestVersion == null) throw new BaseException("未找到简历版本");

        // 校验目标岗位属主
        com.offerpilot.pojo.entity.JobInfo jobInfo = jobInfoMapper.selectById(jobId);
        if (jobInfo == null || !Objects.equals(jobInfo.getUserId(), userId)) {
            throw new BaseException("目标岗位不存在或无权访问");
        }

        String template = promptConfigService.getResumeRevisionPrompt();
        String prompt = template
                .replace("{resumeJson}", String.valueOf(latestVersion.getParsedContent()))
                .replace("{jobJdJson}", String.valueOf(jobInfo.getParsedJd()));

        try {
            String res = aiProxyUtil.generateContent(prompt);
            String jsonResult = extractJsonFromAiResponse(res);
            updateJobMatchScoreIfPresent(jobInfo, jsonResult);
            return jsonResult;
        } catch (Exception e) {
            throw new BaseException("生成简历修改建议失败: " + e.getMessage());
        }
    }

    private void updateJobMatchScoreIfPresent(JobInfo jobInfo, String jsonResult) {
        try {
            cn.hutool.json.JSONObject resultObj = cn.hutool.json.JSONUtil.parseObj(jsonResult);
            Integer score = resultObj.getInt("matchScore");
            if (score != null && score >= 0 && score <= 100) {
                cn.hutool.json.JSONObject jdObj = StrUtil.isNotBlank(jobInfo.getParsedJd())
                        ? cn.hutool.json.JSONUtil.parseObj(jobInfo.getParsedJd())
                        : new cn.hutool.json.JSONObject();
                jdObj.set("最近匹配度", score);
                jobInfo.setParsedJd(jdObj.toString());
                jobInfoMapper.updateById(jobInfo);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
    public RevisionApplyVO applyRevisions(Long resumeId, Long jobId, String appliedJson, Long userId) {
        if (resumeId == null || userId == null) {
            throw new BaseException("简历或用户信息不能为空");
        }
        if (StrUtil.isBlank(appliedJson)) {
            throw new BaseException("修改后的简历内容不能为空");
        }

        Resume originalResume = this.getById(resumeId);
        if (originalResume == null || !Objects.equals(originalResume.getUserId(), userId)) {
            throw new BaseException("原简历不存在或无权访问");
        }

        // 不带 jobId：常规手动编辑，仅在同一主记录下追加版本。
        if (jobId == null) {
            ResumeVersion latestVersion = resumeVersionMapper.selectOne(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ResumeVersion>()
                            .eq(ResumeVersion::getResumeId, resumeId)
                            .orderByDesc(ResumeVersion::getVersionNum)
                            .last("LIMIT 1")
            );
            int nextVersion = (latestVersion != null) ? latestVersion.getVersionNum() + 1 : 1;

            ResumeVersion newVersion = new ResumeVersion();
            newVersion.setResumeId(resumeId);
            newVersion.setVersionNum(nextVersion);
            newVersion.setParsedContent(appliedJson);
            resumeVersionMapper.insert(newVersion);
            return new RevisionApplyVO(
                    "VERSION", originalResume.getId(), originalResume.getTitle(), nextVersion
            );
        }

        // 带 jobId：AI 定制优化，创建全新的简历主记录和独立的首个版本。
        JobInfo jobInfo = jobInfoMapper.selectById(jobId);
        if (jobInfo == null || !Objects.equals(jobInfo.getUserId(), userId)) {
            throw new BaseException("目标岗位不存在或无权访问");
        }
        String jobName = StrUtil.blankToDefault(jobInfo.getJobName(), "目标岗位");

        Resume newResume = new Resume();
        newResume.setUserId(userId);
        newResume.setTitle(originalResume.getTitle() + " (针对: " + jobName + ")");
        newResume.setOriginalFilePath(originalResume.getOriginalFilePath());
        this.save(newResume);

        ResumeVersion newVersion = new ResumeVersion();
        newVersion.setResumeId(newResume.getId());
        newVersion.setVersionNum(1);
        newVersion.setParsedContent(appliedJson);
        resumeVersionMapper.insert(newVersion);
        return new RevisionApplyVO("BRANCH", newResume.getId(), newResume.getTitle(), 1);
    }
    
    @Override
    public java.util.List<java.util.Map<String, Object>> listResumes(Long userId) {
        java.util.List<Resume> resumes = this.list(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Resume>()
                        .eq(Resume::getUserId, userId)
                        .orderByDesc(Resume::getCreatedAt)
        );
        
        java.util.List<java.util.Map<String, Object>> result = new java.util.ArrayList<>();
        for (Resume resume : resumes) {
            ResumeVersion latestVersion = resumeVersionMapper.selectOne(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ResumeVersion>()
                            .eq(ResumeVersion::getResumeId, resume.getId())
                            .orderByDesc(ResumeVersion::getVersionNum)
                            .last("LIMIT 1")
            );
            java.util.Map<String, Object> map = new java.util.HashMap<>();
            map.put("id", resume.getId());
            map.put("title", resume.getTitle());
            map.put("createTime", resume.getCreatedAt() != null ? java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").format(resume.getCreatedAt()) : "");
            map.put("versionNum", latestVersion != null ? latestVersion.getVersionNum() : 1);
            map.put("parsedContent", latestVersion != null ? latestVersion.getParsedContent() : "{}");
            map.put("avatarBase64", resolveAvatarBase64(resume.getOriginalFilePath()));
            result.add(map);
        }
        return result;
    }

    private String resolveAvatarBase64(String filePath) {
        if (StrUtil.isBlank(filePath)) return null;
        return AVATAR_CACHE.computeIfAbsent(filePath, path ->
                java.util.Optional.ofNullable(FileParseUtil.extractPortraitBase64(new File(path)))
        ).orElse(null);
    }

    @Override
    public java.util.List<java.util.Map<String, Object>> listResumeVersions(Long resumeId, Long userId) {
        if (resumeId == null || userId == null) {
            throw new BaseException("简历或用户信息不能为空");
        }
        Resume resume = this.getById(resumeId);
        if (resume == null || !Objects.equals(resume.getUserId(), userId)) {
            throw new BaseException("简历不存在或无权访问");
        }
        java.util.List<ResumeVersion> versions = resumeVersionMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ResumeVersion>()
                        .eq(ResumeVersion::getResumeId, resumeId)
                        .orderByDesc(ResumeVersion::getVersionNum)
        );
        java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        java.util.List<java.util.Map<String, Object>> out = new java.util.ArrayList<>();
        for (ResumeVersion v : versions) {
            java.util.Map<String, Object> item = new java.util.HashMap<>();
            item.put("id", v.getId());
            item.put("versionNum", v.getVersionNum());
            item.put("parsedContent", v.getParsedContent() != null ? v.getParsedContent() : "{}");
            item.put("createTime", v.getCreatedAt() != null ? fmt.format(v.getCreatedAt()) : "");
            out.add(item);
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public java.util.Map<String, Object> rollbackResumeVersion(Long resumeId, Integer targetVersionNum, Long userId) {
        if (resumeId == null || targetVersionNum == null || userId == null) {
            throw new BaseException("回滚参数不能为空");
        }
        Resume resume = this.getById(resumeId);
        if (resume == null || !Objects.equals(resume.getUserId(), userId)) {
            throw new BaseException("简历不存在或无权操作");
        }
        ResumeVersion target = resumeVersionMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ResumeVersion>()
                        .eq(ResumeVersion::getResumeId, resumeId)
                        .eq(ResumeVersion::getVersionNum, targetVersionNum)
                        .last("LIMIT 1")
        );
        if (target == null) {
            throw new BaseException("指定的历史版本不存在");
        }
        ResumeVersion latest = resumeVersionMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ResumeVersion>()
                        .eq(ResumeVersion::getResumeId, resumeId)
                        .orderByDesc(ResumeVersion::getVersionNum)
                        .last("LIMIT 1")
        );
        int nextVersion = (latest != null && latest.getVersionNum() != null) ? latest.getVersionNum() + 1 : 1;
        ResumeVersion restored = new ResumeVersion();
        restored.setResumeId(resumeId);
        restored.setVersionNum(nextVersion);
        restored.setParsedContent(target.getParsedContent());
        resumeVersionMapper.insert(restored);

        java.util.Map<String, Object> res = new java.util.HashMap<>();
        res.put("resumeId", resumeId);
        res.put("restoredFrom", targetVersionNum);
        res.put("versionNum", nextVersion);
        res.put("parsedContent", restored.getParsedContent());
        return res;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteOwnedResume(Long resumeId, Long userId) {
        if (resumeId == null || userId == null) {
            throw new BaseException("简历或用户信息不能为空");
        }
        Resume resume = this.getById(resumeId);
        if (resume == null || !Objects.equals(resume.getUserId(), userId)) {
            throw new BaseException("简历不存在或无权删除");
        }
        this.removeById(resumeId);
        resumeVersionMapper.delete(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ResumeVersion>()
                        .eq(ResumeVersion::getResumeId, resumeId)
        );
    }
}
