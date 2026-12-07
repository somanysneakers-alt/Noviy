package com.example.data

import com.example.model.BonusKind
import com.example.model.ExpenseCategory
import com.example.model.MoscowBonusProgram

object MoscowDiscountCatalog {
    val programs: List<MoscowBonusProgram> = listOf(
        // Транспорт Москвы
        MoscowBonusProgram(
            id = "msk_troika",
            title = "Карта «Тройка» (Кошелёк и МЦД)",
            partner = "Московский транспорт",
            category = ExpenseCategory.TRANSPORT,
            kind = BonusKind.DISCOUNT,
            discountPercent = 18.5,
            maxMonthlySavingRub = null,
            monthlyFeeRub = 0.0,
            shortBadge = "-18.5% • 57 ₽",
            description = "Оплата по «Тройке» вместо разового билета (57 ₽ вместо 70 ₽) и бесплатная пересадка между метро, МЦК и МЦД в течение 90 минут.",
            keywords = listOf("метро", "тройка", "мцд", "мцк", "автобус", "трамвай", "транспорт"),
            defaultEnabled = true
        ),
        MoscowBonusProgram(
            id = "msk_sbp_metro",
            title = "СБП и биометрия в метро и МЦД",
            partner = "НСПК / Московское метро",
            category = ExpenseCategory.TRANSPORT,
            kind = BonusKind.CASHBACK,
            discountPercent = 15.0,
            maxMonthlySavingRub = 1200.0,
            monthlyFeeRub = 0.0,
            shortBadge = "до 15% кешбэк",
            description = "Кешбэк и сниженный тариф при оплате проезда по СБП в приложении «Метро Москвы» или по биометрии на турникетах.",
            keywords = listOf("метро", "сбп", "биометрия", "мцд", "проезд"),
            defaultEnabled = true
        ),
        MoscowBonusProgram(
            id = "msk_yandex_plus_taxi",
            title = "Яндекс Плюс — кешбэк на Такси и Драйв",
            partner = "Яндекс Go / Драйв",
            category = ExpenseCategory.TRANSPORT,
            kind = BonusKind.SUBSCRIPTION,
            discountPercent = 10.0,
            maxMonthlySavingRub = 2000.0,
            monthlyFeeRub = 399.0,
            shortBadge = "10% баллами",
            description = "Баллы Плюса за поездки на Яндекс Go (Комфорт и выше) и каршеринг Драйв по Москве. Подписка окупается при тратах от 4 000 ₽/мес.",
            keywords = listOf("яндекс", "такси", "драйв", "каршеринг", "go"),
            defaultEnabled = false
        ),

        // Продукты и супермаркеты
        MoscowBonusProgram(
            id = "msk_vkusvill_fav",
            title = "ВкусВилл — «Любимый продукт» + скидка 10%",
            partner = "ВкусВилл (Москва)",
            category = ExpenseCategory.GROCERIES,
            kind = BonusKind.DISCOUNT,
            discountPercent = 15.0,
            maxMonthlySavingRub = 3500.0,
            monthlyFeeRub = 0.0,
            shortBadge = "-20% на любимое",
            description = "Скидка 20% на выбранный «Любимый продукт» при покупках от 500 ₽ за 2 дня + скидка 10% по абонементу «Давайте дружить» и зелёные ценники -40%.",
            keywords = listOf("вкусвилл", "vkusvill", "продукты", "молоко", "еда"),
            defaultEnabled = true
        ),
        MoscowBonusProgram(
            id = "msk_x5_paket",
            title = "Х5 Клуб и подписка «Пакет»",
            partner = "Пятёрочка и Перекрёсток",
            category = ExpenseCategory.GROCERIES,
            kind = BonusKind.SUBSCRIPTION,
            discountPercent = 7.0,
            maxMonthlySavingRub = 2500.0,
            monthlyFeeRub = 199.0,
            shortBadge = "5–10% кешбэк",
            description = "Повышенный кешбэк 5% на все покупки, 20% на кофе и 10% на готовую еду в Пятёрочке и Перекрёстке Москвы.",
            keywords = listOf("пятёрочка", "пятерочка", "перекрёсток", "перекресток", "х5", "x5"),
            defaultEnabled = false
        ),
        MoscowBonusProgram(
            id = "msk_bank_groceries",
            title = "Категория банка «Супермаркеты 5%»",
            partner = "Т-Банк / Альфа / ВТБ",
            category = ExpenseCategory.GROCERIES,
            kind = BonusKind.CASHBACK,
            discountPercent = 5.0,
            maxMonthlySavingRub = 3000.0,
            monthlyFeeRub = 0.0,
            shortBadge = "5% кешбэк",
            description = "Ежемесячная повышенная категория 5% на супермаркеты в банковском приложении (лимит возврата обычно 3 000–5 000 ₽ в месяц).",
            keywords = listOf("продукт", "супермаркет", "ашан", "лента", "магнит", "метро", "вкусвилл", "пятёрочка", "перекрёсток", "лавка"),
            defaultEnabled = true
        ),
        MoscowBonusProgram(
            id = "msk_sberprime",
            title = "СберПрайм — Купер, Самокат и Спасибо",
            partner = "Сбер / Самокат / Купер",
            category = ExpenseCategory.GROCERIES,
            kind = BonusKind.SUBSCRIPTION,
            discountPercent = 6.0,
            maxMonthlySavingRub = 2000.0,
            monthlyFeeRub = 199.0,
            shortBadge = "до 7% Спасибо",
            description = "Повышенные бонусы СберСпасибо за заказы продуктов в Самокате, Купере и бесплатная доставка по Москве.",
            keywords = listOf("самокат", "купер", "сбермаркет", "доставка", "спасибо"),
            defaultEnabled = false
        ),

        // Кафе, рестораны и кофе
        MoscowBonusProgram(
            id = "msk_bank_cafe",
            title = "Кешбэк «Кафе и рестораны»",
            partner = "Банковская карта",
            category = ExpenseCategory.CAFES,
            kind = BonusKind.CASHBACK,
            discountPercent = 7.0,
            maxMonthlySavingRub = 2500.0,
            monthlyFeeRub = 0.0,
            shortBadge = "5–10% кешбэк",
            description = "Выбор повышенной категории «Рестораны, кафе и фастфуд» (в среднем 5–7% кешбэка, по акциям дня — до 15%).",
            keywords = listOf("кафе", "ресторан", "кофе", "обед", "ланч", "бургер", "пицца"),
            defaultEnabled = true
        ),
        MoscowBonusProgram(
            id = "msk_coffee_loyalty",
            title = "Абонемент и карты кофеен Москвы",
            partner = "Cofix / Surf / Шоколадница",
            category = ExpenseCategory.CAFES,
            kind = BonusKind.DISCOUNT,
            discountPercent = 14.0,
            maxMonthlySavingRub = 1500.0,
            monthlyFeeRub = 0.0,
            shortBadge = "6-й кофе 0 ₽",
            description = "Бонусная система московских кофеен: каждый 6–7-й напиток бесплатно или кешбэк 10–15% баллами в приложении.",
            keywords = listOf("кофе", "cofix", "surf", "шоколадница", "stars", "латте", "капучино"),
            defaultEnabled = true
        ),
        MoscowBonusProgram(
            id = "msk_million_prizov_cafe",
            title = "«Миллион призов» — скидки в кафе Москвы",
            partner = "Активный гражданин / Правительство Москвы",
            category = ExpenseCategory.CAFES,
            kind = BonusKind.CITY_POINTS,
            discountPercent = 15.0,
            maxMonthlySavingRub = 1000.0,
            monthlyFeeRub = 0.0,
            shortBadge = "до 1 000 ₽/мес",
            description = "Городские баллы за голосования в «Активном гражданине» и проекты Москвы — промокоды на 500–1 000 ₽ в кафе и пекарнях партнёров.",
            keywords = listOf("кафе", "пекарня", "чайхона", "шоколадница", "му-му", "теремок"),
            defaultEnabled = true
        ),

        // Аптеки
        MoscowBonusProgram(
            id = "msk_pharmacy_cards",
            title = "Карты «Горздрав», «Столички» и «36,6»",
            partner = "Аптеки Москвы",
            category = ExpenseCategory.PHARMACY,
            kind = BonusKind.DISCOUNT,
            discountPercent = 5.0,
            maxMonthlySavingRub = 1500.0,
            monthlyFeeRub = 0.0,
            shortBadge = "до 5% + баллы",
            description = "Интернет-заказ в аптеках Москвы с самовывозом часто дешевле витринной цены на 5–10%, плюс списание бонусов по карте аптеки.",
            keywords = listOf("аптека", "горздрав", "столички", "36,6", "ригла", "еаптека", "лекарств"),
            defaultEnabled = true
        ),
        MoscowBonusProgram(
            id = "msk_bank_pharmacy",
            title = "Кешбэк банка «Аптеки 5%»",
            partner = "Банковская карта",
            category = ExpenseCategory.PHARMACY,
            kind = BonusKind.CASHBACK,
            discountPercent = 5.0,
            maxMonthlySavingRub = 2000.0,
            monthlyFeeRub = 0.0,
            shortBadge = "5% кешбэк",
            description = "Дополнительный кешбэк 5% при оплате картой в категории «Аптеки» — суммируется со скидкой аптечной сети.",
            keywords = listOf("аптека", "здоровье", "витамины", "лекарства"),
            defaultEnabled = true
        ),

        // Развлечения и музеи Москвы
        MoscowBonusProgram(
            id = "msk_museum_week",
            title = "Московская музейная неделя",
            partner = "Департамент культуры Москвы",
            category = ExpenseCategory.ENTERTAINMENT,
            kind = BonusKind.CITY_POINTS,
            discountPercent = 35.0,
            maxMonthlySavingRub = 2500.0,
            monthlyFeeRub = 0.0,
            shortBadge = "Бесплатно в 3-ю нед.",
            description = "Вход в более чем 40 музеев и усадеб Москвы (Царицыно, Коломенское, МАММ, Музей Москвы) бесплатный в дни третьей недели каждого месяца.",
            keywords = listOf("музей", "выставка", "усадьба", "царицыно", "коломенское", "галерея"),
            defaultEnabled = true
        ),
        MoscowBonusProgram(
            id = "msk_moskino_card",
            title = "Москино / Карта москвича и кешбэк досуга",
            partner = "Москино / Театры / Банки",
            category = ExpenseCategory.ENTERTAINMENT,
            kind = BonusKind.CASHBACK,
            discountPercent = 10.0,
            maxMonthlySavingRub = 2000.0,
            monthlyFeeRub = 0.0,
            shortBadge = "10% скидка/кешбэк",
            description = "Скидки 10–20% по Карте москвича или Пушкинской карте в сети Москино и театрах + банковский кешбэк 5–10% в категории «Развлечения».",
            keywords = listOf("кино", "москино", "театр", "концерт", "билет", "фитнес", "каро"),
            defaultEnabled = true
        ),

        // ЖКХ и связь
        MoscowBonusProgram(
            id = "msk_mosru_sbp",
            title = "Оплата ЕПД через mos.ru по СБП без комиссии",
            partner = "mos.ru / Мосэнергосбыт",
            category = ExpenseCategory.UTILITIES,
            kind = BonusKind.DISCOUNT,
            discountPercent = 2.0,
            maxMonthlySavingRub = 600.0,
            monthlyFeeRub = 0.0,
            shortBadge = "0% комиссии + 1–2%",
            description = "Оплата московского ЕПД, воды и света через портал mos.ru по СБП или специальной картой без комиссии 1.5–2% и с кешбэком за ЖКХ.",
            keywords = listOf("жкх", "епд", "mos.ru", "мосэнерго", "квартплата", "интернет", "мгтс", "связь"),
            defaultEnabled = true
        ),
        MoscowBonusProgram(
            id = "msk_ag_troika_utilities",
            title = "Баллы «Миллион призов» на Тройку и связь",
            partner = "Активный гражданин",
            category = ExpenseCategory.UTILITIES,
            kind = BonusKind.CITY_POINTS,
            discountPercent = 8.0,
            maxMonthlySavingRub = 1000.0,
            monthlyFeeRub = 0.0,
            shortBadge = "до 1 000 ₽/мес",
            description = "Перевод городских баллов на баланс карты «Тройка», пополнение мобильной связи или оплату парковок в Москве.",
            keywords = listOf("связь", "мобильн", "мтс", "билайн", "мегафон", "tele2", "т2", "жкх"),
            defaultEnabled = false
        ),

        // Покупки и маркетплейсы
        MoscowBonusProgram(
            id = "msk_ozon_wb_wallet",
            title = "Ozon Карта / WB Кошелёк / Яндекс Пэй",
            partner = "Маркетплейсы в Москве",
            category = ExpenseCategory.SHOPPING,
            kind = BonusKind.DISCOUNT,
            discountPercent = 8.0,
            maxMonthlySavingRub = 4000.0,
            monthlyFeeRub = 0.0,
            shortBadge = "-5%…12% кошельком",
            description = "Мгновенная скидка 5–12% при оплате внутренним кошельком Ozon, Wildberries или Яндекс Пэй при заказе в пункты выдачи Москвы.",
            keywords = listOf("ozon", "озон", "wildberries", "wb", "вб", "яндекс маркет", "маркет", "одежда"),
            defaultEnabled = true
        ),
        MoscowBonusProgram(
            id = "msk_base_cashback",
            title = "Базовый кешбэк «1.5% на все покупки»",
            partner = "Любая дебетовая карта с кешбэком",
            category = ExpenseCategory.OTHER,
            kind = BonusKind.CASHBACK,
            discountPercent = 1.5,
            maxMonthlySavingRub = 3000.0,
            monthlyFeeRub = 0.0,
            shortBadge = "1.5% на всё",
            description = "Гарантированный возврат рублями на повседневные траты в Москве, если категория не попала в повышенный кешбэк.",
            keywords = listOf(),
            defaultEnabled = true
        )
    )
}
