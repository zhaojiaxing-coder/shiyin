package com.shiyin.server.service

import com.shiyin.server.config.ShiyinProperties
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.mail.SimpleMailMessage
import org.springframework.mail.javamail.JavaMailSender
import org.springframework.mail.javamail.JavaMailSenderImpl
import org.springframework.stereotype.Service

/**
 * 本地默认不配置 SMTP：验证码/重置 token 仍会入库，但不发信、不回显给调用方。
 * 配置 `shiyin.mail.host=localhost`（docker compose 的 MailHog）后才真正投递。
 */
@Service
class MailService(
    private val properties: ShiyinProperties,
    private val sender: ObjectProvider<JavaMailSender>,
) {
    private val log = LoggerFactory.getLogger(MailService::class.java)

    fun sendVerificationCode(target: String, code: String) {
        if (!ready()) return
        send(target, "拾音验证码", "验证码：$code，5 分钟内有效。若非本人操作请忽略。")
    }

    fun sendResetLink(target: String, token: String) {
        if (!ready()) return
        val url = properties.mail.resetBaseUrl.trimEnd('/') + "?token=$token"
        send(target, "重置拾音密码", "请在 15 分钟内打开：$url。若非本人操作请忽略。")
    }

    private fun ready(): Boolean {
        if (properties.mail.host.isBlank()) {
            log.info("未配置 shiyin.mail.host，跳过邮件投递；凭据已入库，响应不回显")
            return false
        }
        if (sender.getIfAvailable() == null) {
            log.warn("已配置邮件主机但发送器不可用，跳过邮件投递")
            return false
        }
        return true
    }

    private fun send(target: String, subject: String, text: String) {
        val message = SimpleMailMessage().apply {
            setFrom(properties.mail.from)
            setTo(target)
            setSubject(subject)
            setText(text)
        }
        runCatching { sender.getObject().send(message) }
            .onFailure { log.warn("邮件投递失败：{}", it.message) }
    }
}

@Configuration
class MailSenderConfig {
    @Bean
    @ConditionalOnProperty(prefix = "shiyin.mail", name = ["host"])
    fun javaMailSender(properties: ShiyinProperties): JavaMailSender = JavaMailSenderImpl().apply {
        host = properties.mail.host
        port = properties.mail.port
        username = System.getenv("SHIYIN_MAIL_USERNAME") ?: ""
        password = System.getenv("SHIYIN_MAIL_PASSWORD") ?: ""
    }
}
