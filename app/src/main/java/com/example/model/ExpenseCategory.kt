package com.example.model

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.DirectionsSubway
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.ui.theme.CatCafes
import com.example.ui.theme.CatEntertainment
import com.example.ui.theme.CatGroceries
import com.example.ui.theme.CatOther
import com.example.ui.theme.CatPharmacy
import com.example.ui.theme.CatShopping
import com.example.ui.theme.CatTransport
import com.example.ui.theme.CatUtilities

enum class ExpenseCategory(
    val displayName: String,
    val subtitle: String,
    val icon: ImageVector,
    val accentColor: Color,
    val quickMerchants: List<String>
) {
    TRANSPORT(
        displayName = "Транспорт",
        subtitle = "Метро, МЦД, такси, парковки",
        icon = Icons.Rounded.DirectionsSubway,
        accentColor = CatTransport,
        quickMerchants = listOf("Метро (Тройка)", "Яндекс Go", "Аэроэкспресс", "Парковка МСК")
    ),
    GROCERIES(
        displayName = "Продукты",
        subtitle = "ВкусВилл, Пятёрочка, Перекрёсток",
        icon = Icons.Rounded.ShoppingCart,
        accentColor = CatGroceries,
        quickMerchants = listOf("ВкусВилл", "Пятёрочка", "Перекрёсток", "Яндекс Лавка")
    ),
    CAFES(
        displayName = "Кафе и кофе",
        subtitle = "Кофейни, рестораны, доставка",
        icon = Icons.Rounded.LocalCafe,
        accentColor = CatCafes,
        quickMerchants = listOf("Cofix", "Шоколадница", "Surf Coffee", "Обед в кафе")
    ),
    PHARMACY(
        displayName = "Аптеки",
        subtitle = "Горздрав, Столички, ЕАПТЕКА",
        icon = Icons.Rounded.MedicalServices,
        accentColor = CatPharmacy,
        quickMerchants = listOf("Аптека Столички", "Горздрав", "ЕАПТЕКА", "Ригла")
    ),
    ENTERTAINMENT(
        displayName = "Досуг и музеи",
        subtitle = "Кино, театры, музеи Москвы",
        icon = Icons.Rounded.ConfirmationNumber,
        accentColor = CatEntertainment,
        quickMerchants = listOf("Москино", "Музей Москвы", "Театр", "Фитнес-клуб")
    ),
    UTILITIES(
        displayName = "ЖКХ и связь",
        subtitle = "mos.ru, ЕПД, интернет, сотовая связь",
        icon = Icons.Rounded.Home,
        accentColor = CatUtilities,
        quickMerchants = listOf("ЕПД (mos.ru)", "Электроэнергия", "Интернет МГТС", "Мобильная связь")
    ),
    SHOPPING(
        displayName = "Покупки",
        subtitle = "Ozon, Wildberries, одежда, техника",
        icon = Icons.Rounded.ShoppingBag,
        accentColor = CatShopping,
        quickMerchants = listOf("Ozon", "Wildberries", "Яндекс Маркет", "ТЦ Авиапарк")
    ),
    OTHER(
        displayName = "Прочее",
        subtitle = "Другие расходы за месяц",
        icon = Icons.Rounded.Category,
        accentColor = CatOther,
        quickMerchants = listOf("Бытовые услуги", "Подарки", "Подписки")
    );

    companion object {
        fun fromName(name: String): ExpenseCategory =
            entries.firstOrNull { it.name == name } ?: OTHER
    }
}
