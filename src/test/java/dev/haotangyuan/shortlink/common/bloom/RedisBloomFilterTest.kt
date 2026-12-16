package dev.haotangyuan.shortlink.common.bloom

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.data.redis.core.StringRedisTemplate
import org.springframework.data.redis.core.script.RedisScript
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Statement
import javax.sql.DataSource

class RedisBloomFilterTest {

    private val redis = mock(StringRedisTemplate::class.java)
    private val filter = RedisBloomFilter(KEY, redis)

    private fun stubExists(item: String, result: Long?) {
        `when`(redis.execute(any<RedisScript<Long>>(), eq(listOf(KEY)), eq("exists"), eq(item))).thenReturn(result)
    }

    @Test
    fun containsFollowsTheFilterWhenItExists() {
        stubExists("s/hit", 1L)
        stubExists("s/miss", 0L)

        assertTrue(filter.contains("s/hit"))
        assertFalse(filter.contains("s/miss"))
    }

    @Test
    fun missingFilterIsTreatedAsMaybeExisting() {
        // 过滤器不存在时脚本返回 -1，不能把已有短链接判为不存在
        stubExists("s/any", -1L)

        assertTrue(filter.contains("s/any"))
    }

    @Test
    fun initializerSkipsFiltersThatAlreadyExist() {
        val dataSource = mock(DataSource::class.java)
        `when`(redis.hasKey(KEY)).thenReturn(true)
        `when`(redis.hasKey(USERNAME_KEY)).thenReturn(true)

        BloomFilterInitializer(filter, RedisBloomFilter(USERNAME_KEY, redis), redis, dataSource)
            .afterSingletonsInstantiated()

        verify(dataSource, never()).connection
        verify(redis, never()).rename(any(), any())
    }

    @Test
    fun initializerBuildsIntoATemporaryKeyAndRenamesWhenDone() {
        val resultSet = mock(ResultSet::class.java)
        `when`(resultSet.next()).thenReturn(true, true, false)
        `when`(resultSet.getString(1)).thenReturn("s/a", "s/b")
        val statement = mock(Statement::class.java)
        `when`(statement.executeQuery(any())).thenReturn(resultSet)
        val connection = mock(Connection::class.java)
        `when`(connection.createStatement()).thenReturn(statement)
        val dataSource = mock(DataSource::class.java)
        `when`(dataSource.connection).thenReturn(connection)
        `when`(redis.hasKey(KEY)).thenReturn(false)
        `when`(redis.hasKey(USERNAME_KEY)).thenReturn(true)

        BloomFilterInitializer(filter, RedisBloomFilter(USERNAME_KEY, redis), redis, dataSource)
            .afterSingletonsInstantiated()

        val building = "$KEY:building"
        val order = inOrder(redis)
        order.verify(redis).delete(building)
        order.verify(redis).execute(any<RedisScript<Long>>(), eq(listOf(building)), eq("reserve"), eq("0.001"), eq("1000000"))
        order.verify(redis).execute(any<RedisScript<Long>>(), eq(listOf(building)), eq("madd"), eq("s/a"), eq("s/b"))
        order.verify(redis).rename(building, KEY)
        // 正式 key 在回填完成前不被写入
        verify(redis, never()).execute(any<RedisScript<Long>>(), eq(listOf(KEY)), eq("reserve"), any(), any())
    }

    private companion object {
        const val KEY = "short-link:bloom:short-uri"
        const val USERNAME_KEY = "short-link:bloom:username"
    }
}
