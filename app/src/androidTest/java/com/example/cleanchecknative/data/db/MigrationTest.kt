package com.example.cleanchecknative.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 병원 태블릿의 DB(버전 4)를 버전 5로 올려도 기존 손씻기 기록이 남고, 예전 판정(1)으로 표시되는지 확인한다.
 * 버전 4 스키마는 app/schemas/.../4.json에서 만든다.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val testDb = "migration-test"

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    // 기기 테스트는 minSdk 25에서 dex로 바뀌므로 메서드 이름에 공백을 쓸 수 없다(API 30 미만). 그래서 백틱 한국어 이름 대신 밑줄을 쓴다.
    @Test
    fun migrate4To5_keepsWashResults_andSetsJudgeVersion1() {
        helper.createDatabase(testDb, 4).apply {
            execSQL("INSERT INTO users (id, name, age, gender, photo_path, embedding) VALUES ('u1', '테스트', 30, 'F', '/x', '0.1,0.2')")
            execSQL(
                "INSERT INTO wash_results (user_id, user_name, user_age, timestamp, elapsed_time, total_progress, " +
                    "cleansed_left_palm, cleansed_right_palm, cleansed_left_back, cleansed_right_back, " +
                    "video_path, screenshot_path, metadata_path, is_uploaded) " +
                    "VALUES ('u1', '테스트', 30, 1700000000000, 60, 0.5, 'true', 'false', 'false', 'false', NULL, NULL, NULL, 0)"
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(testDb, 5, true, MIGRATION_4_5)

        db.query("SELECT judge_version, user_name FROM wash_results").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
            assertEquals("테스트", cursor.getString(1))
        }
    }
}
