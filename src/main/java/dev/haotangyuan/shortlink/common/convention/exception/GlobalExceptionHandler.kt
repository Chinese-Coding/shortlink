package dev.haotangyuan.shortlink.common.convention.exception

import dev.haotangyuan.shortlink.common.convention.errorcode.BaseErrorCode
import dev.haotangyuan.shortlink.common.convention.result.Result
import dev.haotangyuan.shortlink.common.convention.result.Results
import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.servlet.resource.NoResourceFoundException

/**
 * 全局异常处理器
 *
 * @author haotangyuan
 */
@RestControllerAdvice
class GlobalExceptionHandler {
    /** 拦截参数验证异常 */
    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun validExceptionHandler(request: HttpServletRequest, ex: MethodArgumentNotValidException): Result<*> {
        val message = ex.bindingResult.fieldErrors.firstOrNull()?.defaultMessage.orEmpty()
        log.warn("[{}] {} [ex] {}", request.method, request.requestURL.toString(), message)
        return Results.failure(BaseErrorCode.CLIENT_ERROR.code(), message)
    }

    /** 拦截应用内抛出的异常 */
    @ExceptionHandler(AbstractException::class)
    fun abstractException(request: HttpServletRequest, ex: AbstractException): Result<*> {
        val url = request.requestURL.toString()
        val cause = ex.cause
        when {
            cause != null -> log.error("[{}] {} [ex] {}", request.method, url, ex.toString(), cause)
            ex is ClientException -> log.warn("[{}] {} [ex] {}", request.method, url, ex.toString())
            else -> log.error("[{}] {} [ex] {}", request.method, url, ex.toString())
        }
        return Results.failure(ex)
    }

    /**
     * 请求的路径没有接口也没有静态文件（如 `/`、`/favicon.ico`），返回 404。
     * 不交给下面的兜底处理，否则每次都打一条带堆栈的 ERROR 日志，且返回 HTTP 200。
     */
    @ExceptionHandler(NoResourceFoundException::class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    fun noResourceFoundHandler(request: HttpServletRequest, ex: NoResourceFoundException): Result<*> {
        log.debug("[{}] {} [ex] {}", request.method, request.requestURL.toString(), ex.message)
        return Results.failure(BaseErrorCode.CLIENT_ERROR.code(), "资源不存在")
    }

    /** 拦截未捕获异常 */
    @ExceptionHandler(Throwable::class)
    fun defaultErrorHandler(request: HttpServletRequest, throwable: Throwable): Result<*> {
        log.error("[{}] {} ", request.method, request.requestURL.toString(), throwable)
        return Results.failure()
    }

    companion object {
        private val log = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)
    }
}
