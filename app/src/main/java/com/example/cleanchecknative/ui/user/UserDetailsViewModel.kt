// 2026-12-20 commoner-choi 수정: 저장이 끝난 뒤 돌아오게 하고, 얼굴을 다시 찍으면 같은 사용자의 사진과 특징값을 바꿈, 다시 찍기 전 얼굴 사진을 지움 (Apache License 2.0 4(b) 변경 고지)
package com.example.cleanchecknative.ui.user

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cleanchecknative.data.MediaCleaner
import com.example.cleanchecknative.data.db.AppDatabase
import com.example.cleanchecknative.data.db.UserEntity
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UserDetailsViewModel(application: Application) : AndroidViewModel(application) {

    private val userDao = AppDatabase.getDatabase(application).userDao()

    private val _user = MutableStateFlow<UserEntity?>(null)
    val user = _user.asStateFlow()

    fun loadUser(userId: String) {
        viewModelScope.launch {
            _user.value = userDao.getUserById(userId)
        }
    }

    /**
     * 사용자를 새로 등록하거나 고치고, 저장했으면 true를 돌려준다. 화면은 이 함수가 끝난 뒤에 닫아야 한다.
     * 예전에는 저장을 띄워 둔 채 바로 화면을 닫아, 화면과 함께 저장이 취소되면 등록이 빠질 수 있었다.
     *
     * @param id null이면 새 사용자. 이때는 newPhotoPath와 newEmbedding이 있어야 한다.
     * @param newPhotoPath, newEmbedding 기존 사용자가 얼굴을 다시 찍었으면 그 사진과 특징값. 없으면 기존 값을 둔다.
     *   예전에는 다시 찍으면 새 사용자가 생겨 한 사람의 기록이 둘로 나뉘었다.
     */
    suspend fun saveOrUpdateUser(
        id: String?,
        name: String,
        age: Int,
        gender: String,
        newPhotoPath: String?,
        newEmbedding: FloatArray?
    ): Boolean = withContext(NonCancellable) {
        if (id == null) {
            if (newPhotoPath == null || newEmbedding == null) return@withContext false
            userDao.insertUser(
                UserEntity(
                    name = name,
                    age = age,
                    gender = gender,
                    photoPath = newPhotoPath,
                    embedding = newEmbedding
                )
            )
            true
        } else {
            val existingUser = userDao.getUserById(id) ?: return@withContext false
            userDao.updateUser(
                existingUser.copy(
                    name = name,
                    age = age,
                    gender = gender,
                    photoPath = newPhotoPath ?: existingUser.photoPath,
                    embedding = newEmbedding ?: existingUser.embedding
                )
            )
            // 얼굴을 다시 찍었으면 예전 얼굴 사진은 더 쓰지 않으므로 지운다.
            if (newPhotoPath != null && newPhotoPath != existingUser.photoPath) {
                MediaCleaner.deleteOwnedFile(getApplication(), existingUser.photoPath)
            }
            true
        }
    }
}