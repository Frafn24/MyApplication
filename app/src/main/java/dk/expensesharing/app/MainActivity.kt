package dk.expensesharing.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dk.expensesharing.app.data.AppContainer
import dk.expensesharing.app.navigation.AppNavigation
import dk.expensesharing.app.notifications.AppNotifications
import dk.expensesharing.app.ui.theme.ExpenseSharingTheme

class MainActivity : ComponentActivity() {
    private val appContainer by lazy {
        AppContainer.getInstance(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppNotifications.createChannels(this)
        setContent {
            ExpenseSharingTheme {
                AppNavigation(appContainer)
            }
        }
    }
}
