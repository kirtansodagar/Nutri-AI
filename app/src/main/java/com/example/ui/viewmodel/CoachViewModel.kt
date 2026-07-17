package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.NutriApplication
import com.example.data.model.ChatMessage
import com.example.data.model.LoggedFood
import com.example.data.model.UserGoal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface ChatUiState {
    object Idle : ChatUiState
    object Sending : ChatUiState
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CoachViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as NutriApplication
    private val repository = app.repository
    private val cloudRepo = app.cloudRepository

    private val _chatUiState = MutableStateFlow<ChatUiState>(ChatUiState.Idle)
    val chatUiState: StateFlow<ChatUiState> = _chatUiState.asStateFlow()

    val chatMessages: StateFlow<List<ChatMessage>> = repository.getAllChatMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val userGoal: StateFlow<UserGoal> = repository.getUserGoal()
        .flatMapLatest { goal -> MutableStateFlow(goal ?: UserGoal()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserGoal())

    // Selected Date from dashboard (we use today as default for chatbot logs)
    val selectedDateString = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date())

    val loggedFoods: StateFlow<List<LoggedFood>> = repository.getFoodsForDate(selectedDateString)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repository.getAllChatMessages().collect { list ->
                if (list.isEmpty()) {
                    repository.insertChatMessage(
                        ChatMessage(
                            sender = "ai",
                            message = "Hi there! I am your AI Nutrition Coach. You can log food by talking to me (e.g. 'I had avocado toast for breakfast'), ask for recipe recommendations, or upload a photo of your meal to let me analyze it instantly! How can I help you today?"
                        )
                    )
                }
            }
        }
    }

    fun sendChatMessage(message: String) {
        if (message.isBlank()) return
        val userMsg = ChatMessage(sender = "user", message = message)
        _chatUiState.value = ChatUiState.Sending

        viewModelScope.launch(Dispatchers.IO) {
            cloudRepo.insertChatMessage(userMsg)

            val customKey = userGoal.value.groqApiKey
            val activeKey = if (customKey.isNotBlank()) customKey else BuildConfig.GROQ_API_KEY
            
            if (activeKey.isEmpty() || activeKey == "MY_GROQ_API_KEY") {
                // If using secure Supabase proxy, we pass the Supabase Anon Key as Auth token
                val authKey = BuildConfig.SUPABASE_KEY
                executeCoachRequest(message, authKey)
            } else {
                executeCoachRequest(message, activeKey)
            }
        }
    }

    private suspend fun executeCoachRequest(message: String, authKey: String) {
        try {
            val goal = userGoal.value
            val todayFoods = loggedFoods.value
            val history = chatMessages.value

            val response = repository.chatWithCoach(
                userMessage = message,
                history = history,
                goal = goal,
                todayFoods = todayFoods,
                selectedDateString = selectedDateString,
                apiKey = authKey,
                model = "llama-3.3-70b-versatile"
            )

            cloudRepo.insertChatMessage(
                ChatMessage(sender = "ai", message = response.reply)
            )

            if (response.foodToLog != null) {
                cloudRepo.logFood(response.foodToLog)
                cloudRepo.insertChatMessage(
                    ChatMessage(
                        sender = "ai",
                        message = "📝 System: I've automatically added *${response.foodToLog.name}* (${response.foodToLog.quantity}) to your *${response.foodToLog.mealType}* log! (${response.foodToLog.calories} kcal)"
                    )
                )
            }
        } catch (e: Exception) {
            cloudRepo.insertChatMessage(
                ChatMessage(sender = "ai", message = "Sorry, I had trouble connecting: ${e.localizedMessage ?: "Network error"}")
            )
        } finally {
            _chatUiState.value = ChatUiState.Idle
        }
    }

    fun clearChat() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearChat()
            cloudRepo.insertChatMessage(
                ChatMessage(
                    sender = "ai",
                    message = "Hi! Let's start fresh. Tell me what you ate today or ask me a nutrition question!"
                )
            )
        }
    }
}
