package cn.yokumi.ourtrips

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import cn.yokumi.ourtrips.ui.OurTripsApp
import cn.yokumi.ourtrips.ui.theme.OurTripsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            OurTripsTheme {
                OurTripsApp()
            }
        }
    }
}
