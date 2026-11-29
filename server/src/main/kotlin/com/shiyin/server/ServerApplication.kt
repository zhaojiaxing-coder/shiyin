package com.shiyin.server

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.runApplication
import com.shiyin.server.config.ShiyinProperties

@SpringBootApplication
@EnableConfigurationProperties(ShiyinProperties::class)
class ServerApplication

fun main(args: Array<String>) {
    runApplication<ServerApplication>(*args)
}
