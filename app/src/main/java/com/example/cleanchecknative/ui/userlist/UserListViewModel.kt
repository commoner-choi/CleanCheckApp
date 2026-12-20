// 2026-12-20 commoner-choi 수정: 삭제 확인 창에 쓸 손씻기 기록 수 조회, 사용자를 지우면 기록 파일과 얼굴 사진도 지움 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.userlist

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleanchecknative.data.MediaCleaner
import com.example.cleanchecknative.data.db.AppDatabase
import com.example.cleanchecknative.data.db.UserEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UserListViewModel(application: Application) : AndroidViewModel(application) {

    private val userDao = AppDatabase.getDatabase(application).userDao()
    private val washResultDao = AppDatabase.getDatabase(application).washResultDao()

    private val _users = MutableStateFlow<List<UserEntity>>(emptyList())
    val users = _users.asStateFlow()

    init {
        loadUsers()
    }

    fun loadUsers() {
        viewModelScope.launch {
            _users.value = userDao.getAllUsers()
        }
    }

    /** 이 사용자를 지우면 함께 지워지는 손씻기 기록 수 */
    suspend fun washResultCount(userId: String): Int = washResultDao.countResultsForUser(userId)

    /** 사용자와 그 기록(외래 키 CASCADE)을 지우고, 기록의 영상·스크린샷·결과 파일과 얼굴 사진도 지운다. */
    fun deleteUser(user: UserEntity) {
        viewModelScope.launch {
            withContext(Dispatchers.IO + NonCancellable) {
                val results = washResultDao.getResultsForUser(user.id)
                userDao.deleteUser(user)
                val app = getApplication<Application>()
                results.forEach { MediaCleaner.deleteResultMedia(app, it) }
                MediaCleaner.deleteOwnedFile(app, user.photoPath)
            }
            loadUsers() // Refresh the list
        }
    }
}
