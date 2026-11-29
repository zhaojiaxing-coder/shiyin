package com.shiyin.server.config

import io.jsonwebtoken.Jwts
import io.jsonwebtoken.security.Keys
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.stereotype.Component
import org.springframework.stereotype.Service
import org.springframework.web.filter.OncePerRequestFilter
import java.util.Date
import javax.crypto.SecretKey

/**
 * 配置全部来自 `application.yml` 的 `${ENV:default}` 占位，密钥不落代码。
 */
@ConfigurationProperties(prefix = "shiyin")
data class ShiyinProperties(
    val jwt: Jwt = Jwt(),
    val uploadDir: String = "./data/uploads",
    val maxUploadBytes: Long = 20L * 1024 * 1024,
    val maxCoverBytes: Long = 5L * 1024 * 1024,
    val mail: Mail = Mail(),
) {
    data class Jwt(
        val secret: String = "",
        val issuer: String = "shiyin-server",
        val ttlSeconds: Long = 86_400,
    )

    /** 找回密码发信配置；本地由 MailHog 捕获，默认空 host 表示不启用邮件。 */
    data class Mail(
        val host: String = "",
        val port: Int = 25,
        val from: String = "no-reply@shiyin.local",
        val resetBaseUrl: String = "http://localhost:8080/reset-password",
    )
}

@Service
class JwtService(private val properties: ShiyinProperties) {

    private val key: SecretKey = Keys.hmacShaKeyFor(properties.jwt.secret.toByteArray())

    fun issue(userId: Long, username: String): String = Jwts.builder()
        .subject(userId.toString())
        .claim("username", username)
        .issuer(properties.jwt.issuer)
        .issuedAt(Date())
        .expiration(Date(System.currentTimeMillis() + properties.jwt.ttlSeconds * 1000))
        .signWith(key)
        .compact()

    /** 解析失败一律返回 null，由入口点统一转 401，不向调用方区分「过期」与「伪造」。 */
    fun userId(token: String): Long? = runCatching {
        Jwts.parser()
            .verifyWith(key)
            .requireIssuer(properties.jwt.issuer)
            .build()
            .parseSignedClaims(token)
            .payload
            .subject
            ?.toLongOrNull()
    }.getOrNull()
}

@Component
class JwtAuthenticationFilter(private val jwtService: JwtService) : OncePerRequestFilter() {

    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain,
    ) {
        val header = request.getHeader("Authorization")
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            val userId = jwtService.userId(header.removePrefix(BEARER_PREFIX).trim())
            if (userId != null && SecurityContextHolder.getContext().authentication == null) {
                val authentication = UsernamePasswordAuthenticationToken(userId.toString(), null, emptyList())
                authentication.details = WebAuthenticationDetailsSource().buildDetails(request)
                SecurityContextHolder.getContext().authentication = authentication
            }
        }
        filterChain.doFilter(request, response)
    }

    private companion object {
        const val BEARER_PREFIX = "Bearer "
    }
}

@Configuration
@EnableWebSecurity
class SecurityConfig(private val jwtAuthenticationFilter: JwtAuthenticationFilter) {

    /** PBKDF2（Spring Security 5.8 参数集）：盐与迭代次数编码在同一个字符串里，库里只存一列。 */
    @Bean
    fun passwordEncoder(): PasswordEncoder = Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8()

    @Bean
    fun filterChain(http: HttpSecurity): SecurityFilterChain {
        http
            .csrf { it.disable() }
            .cors { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests { registry ->
                registry
                    .requestMatchers(
                        "/api/auth/register",
                        "/api/auth/login",
                        "/api/auth/verify-code/send",
                        "/api/auth/password-reset/request",
                        "/api/auth/password-reset/confirm",
                        "/health",
                    ).permitAll()
                    .anyRequest().authenticated()
            }
            .exceptionHandling { handling ->
                handling.authenticationEntryPoint { _, response, _ ->
                    response.status = HttpServletResponse.SC_UNAUTHORIZED
                    response.contentType = "application/json;charset=UTF-8"
                    response.writer.write("""{"code":"unauthorized","message":"缺少或无效的登录凭证"}""")
                }
            }
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter::class.java)

        return http.build()
    }
}
