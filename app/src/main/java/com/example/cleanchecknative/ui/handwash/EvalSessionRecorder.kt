package com.example.cleanchecknative.ui.handwash

import android.util.Log
import com.example.cleanchecknative.coverage.FrameObservation
import com.example.cleanchecknative.coverage.eval.SessionLogWriter
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStreamWriter
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 평가용 빌드에서 판정 엔진에 넣은 관찰을 <sessionId>.jsonl에 한 줄씩 남긴다.
 * 파일 쓰기는 전용 스레드 하나에서 순서대로 한다. 화면 스레드는 넘기기만 한다.
 */
class EvalSessionRecorder(dir: File, sessionId: String) : Closeable {

    private val file = File(dir, "$sessionId.jsonl")
    private val executor = Executors.newSingleThreadExecutor()
    private val closed = AtomicBoolean(false)

    // 아래 두 값은 전용 스레드에서만 읽고 쓴다.
    private var writer: SessionLogWriter? = null
    private var failed = false

    init {
        submit {
            writer = SessionLogWriter(OutputStreamWriter(FileOutputStream(file, true), Charsets.UTF_8).buffered())
        }
    }

    fun append(observation: FrameObservation) {
        if (closed.get()) return
        submit { writer?.append(observation) }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        submit {
            writer?.close()
            writer = null
        }
        executor.shutdown()
    }

    private fun submit(task: () -> Unit) {
        try {
            executor.execute {
                if (failed) return@execute
                try {
                    task()
                } catch (e: IOException) {
                    // 저장 공간 부족 등. 이 세션 기록은 여기서 멈추고, 채점 때 잘린 마지막 줄은 버려진다.
                    failed = true
                    Log.e("EvalSessionRecorder", "관찰 기록 실패: ${file.name}", e)
                }
            }
        } catch (e: RejectedExecutionException) {
            // close 뒤에 들어온 작업은 버린다.
        }
    }
}
