// 2026-12-20 commoner-choi 수정: 삭제 확인 창에 쓸 손씻기 기록 수 조회 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.userlist

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleanchecknative.data.db.AppDatabase
import com.example.cleanchecknative.data.db.UserEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

    fun deleteUser(user: UserEntity) {
        viewModelScope.launch {
            userDao.deleteUser(user)
            loadUsers() // Refresh the list
        }
    }
}
