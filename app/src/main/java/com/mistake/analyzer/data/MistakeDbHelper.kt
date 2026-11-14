package com.mistake.analyzer.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 错题数据库。
 *
 * 建表与迁移语句全部来自 [DbSchema]，那里不依赖任何 Android 类型，
 * 因此这套语句能在 JVM 单元测试里用真实的 SQLite 引擎完整执行一遍。
 */
internal class MistakeDbHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DbSchema.DB_NAME,
    null,
    DbSchema.DB_VERSION
) {

    override fun onCreate(db: SQLiteDatabase) {
        DbSchema.createStatements().forEach { db.execSQL(it) }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        DbSchema.upgradeStatements(oldVersion).forEach { db.execSQL(it) }
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 用户装回旧版本时直接重建，避免因缺少列而反复崩溃
        DbSchema.dropStatements().forEach { db.execSQL(it) }
        onCreate(db)
    }
}
