package com.example.cleanchecknative.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 4 → 5: 손씻기 기록에 판정 버전 열을 추가한다.
 * 기존 기록은 예전 판정으로 낸 것이므로 1, 새 판정(coverage-engine)으로 낸 기록은 2다.
 * 새 판정이 더 엄격해 같은 손씻기도 점수가 낮게 나오므로, 두 버전을 섞어 분석하지 않게 하려는 것이다.
 */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE wash_results ADD COLUMN judge_version INTEGER NOT NULL DEFAULT 1")
    }
}
