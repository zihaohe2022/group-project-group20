package com.fitfuel.app.data

import com.fitfuel.app.model.Meal

/**
 * Proof-of-concept meals for the recommendation module.
 * These values are intentionally normalized for a stable demo.
 */
// 195B Weeks 5-6: Demo catalog tags now include cuisine/flavor attributes for preference learning.
object DemoMeals {
    val caesarSalad = Meal(
        id = "caesar_salad",
        name = "Caesar Salad",
        calories = 350,
        protein = 12,
        tags = listOf("italian", "salad", "savory", "light", "lower-calorie"),
        emoji = "🥗",
        description = "A lighter option that fits tighter calorie budgets."
    )

    val carbonara = Meal(
        id = "carbonara",
        name = "Spaghetti Carbonara",
        calories = 500,
        protein = 18,
        tags = listOf("italian", "pasta", "savory", "comfort", "higher-calorie"),
        emoji = "🍝",
        description = "A richer pasta option with moderate protein and higher calories."
    )

    val filetMignon = Meal(
        id = "filet_mignon",
        name = "Filet Mignon",
        calories = 550,
        protein = 40,
        tags = listOf("beef", "steak", "savory", "high-protein", "premium"),
        emoji = "🥩",
        description = "A protein-forward option that fits muscle-focused days well."
    )
    val grilledChickenWrap = Meal(
        id = "grilled_chicken_wrap",
        name = "Grilled Chicken Wrap",
        calories = 450,
        protein = 32,
        tags = listOf("chicken", "lunch", "quick", "balanced", "high-protein"),
        emoji = "🌯",
        description = "A well-rounded midday meal with lean protein and whole grains."
    )

    val avocadoToast = Meal(
        id = "avocado_toast",
        name = "Avocado Toast",
        calories = 300,
        protein = 8,
        tags = listOf("breakfast", "vegetarian", "quick", "healthy-fats"),
        emoji = "🥑",
        description = "A trendy, quick breakfast packed with healthy fats and fiber."
    )

    val salmonBowl = Meal(
        id = "salmon_bowl",
        name = "Teriyaki Salmon Bowl",
        calories = 620,
        protein = 35,
        tags = listOf("fish", "seafood", "rice", "savory", "omega-3"),
        emoji = "🐟",
        description = "A nutrient-dense bowl featuring fatty fish and steamed veggies."
    )

    val lentilSoup = Meal(
        id = "lentil_soup",
        name = "Hearty Lentil Soup",
        calories = 280,
        protein = 16,
        tags = listOf("vegan", "plant-based", "soup", "high-fiber"),
        emoji = "🥣",
        description = "A comforting, plant-based bowl loaded with complex carbs and fiber."
    )

    val beefStirFry = Meal(
        id = "beef_stir_fry",
        name = "Beef & Broccoli Stir Fry",
        calories = 480,
        protein = 30,
        tags = listOf("beef", "asian", "savory", "vegetables", "quick"),
        emoji = "🍳",
        description = "A fast, savory weeknight staple with crisp veggies and tender steak."
    )

    val yogurtParfait = Meal(
        id = "yogurt_parfait",
        name = "Greek Yogurt Parfait",
        calories = 220,
        protein = 20,
        tags = listOf("snack", "breakfast", "sweet", "high-protein"),
        emoji = "🍨",
        description = "A sweet, protein-rich snack layered with berries and granola."
    )

    val veggieBurger = Meal(
        id = "veggie_burger",
        name = "Black Bean Veggie Burger",
        calories = 410,
        protein = 15,
        tags = listOf("vegetarian", "burger", "savory", "plant-based"),
        emoji = "🍔",
        description = "A satisfying meat-free alternative that goes great with sweet potato fries."
    )

    val proteinPancakes = Meal(
        id = "protein_pancakes",
        name = "Protein Pancakes",
        calories = 380,
        protein = 28,
        tags = listOf("breakfast", "high-protein", "sweet"),
        emoji = "🥞",
        description = "A macro-friendly take on a breakfast classic to start the day strong."
    )

    val tunaSalad = Meal(
        id = "tuna_salad",
        name = "Classic Tuna Salad",
        calories = 340,
        protein = 26,
        tags = listOf("fish", "seafood", "savory", "lower-carb", "quick"),
        emoji = "🥫",
        description = "A simple, low-carb staple that takes minutes to prepare."
    )

    val margheritaPizza = Meal(
        id = "margherita_pizza",
        name = "Margherita Pizza",
        calories = 750,
        protein = 24,
        tags = listOf("italian", "pizza", "savory", "comfort", "higher-calorie"),
        emoji = "🍕",
        description = "A delicious Italian classic perfect for a weekend cheat meal or refeed."
    )

    val spicyTunaRoll = Meal(
        id = "spicy_tuna_roll",
        name = "Spicy Tuna Roll",
        calories = 320,
        protein = 14,
        tags = listOf("japanese", "sushi", "fish", "seafood", "rice", "savory", "spicy", "lighter-option"),
        emoji = "🍣",
        description = "A light and flavorful roll perfect for a quick bite."
    )

    val chickenTikkaMasala = Meal(
        id = "chicken_tikka_masala",
        name = "Chicken Tikka Masala",
        calories = 550,
        protein = 38,
        tags = listOf("indian", "curry", "chicken", "spicy", "comfort"),
        emoji = "🍛",
        description = "A rich and warming curry packed with protein."
    )

    val berryOatmeal = Meal(
        id = "berry_oatmeal",
        name = "Berry Oatmeal",
        calories = 250,
        protein = 7,
        tags = listOf("breakfast", "vegan", "high-fiber"),
        emoji = "🥣",
        description = "A warm, heart-healthy start to your morning."
    )

    val steakTacos = Meal(
        id = "steak_tacos",
        name = "Street Steak Tacos",
        calories = 450,
        protein = 28,
        tags = listOf("beef", "mexican", "savory", "quick"),
        emoji = "🌮",
        description = "Savory grilled steak on corn tortillas with fresh cilantro and onion."
    )

    val quinoaSalad = Meal(
        id = "quinoa_salad",
        name = "Mediterranean Quinoa Salad",
        calories = 310,
        protein = 10,
        tags = listOf("mediterranean", "vegetarian", "salad", "light"),
        emoji = "🥗",
        description = "A refreshing, grain-based salad with feta and olives."
    )

    val porkRamen = Meal(
        id = "pork_ramen",
        name = "Tonkotsu Pork Ramen",
        calories = 600,
        protein = 25,
        tags = listOf("japanese", "soup", "noodles", "savory", "comfort"),
        emoji = "🍜",
        description = "A deeply flavorful, rich broth topped with tender pork belly."
    )

    val turkeySandwich = Meal(
        id = "turkey_sandwich",
        name = "Roast Turkey Sandwich",
        calories = 400,
        protein = 30,
        tags = listOf("lunch", "sandwich", "quick", "high-protein"),
        emoji = "🥪",
        description = "A classic deli favorite loaded with lean meat."
    )

    val eggplantParmesan = Meal(
        id = "eggplant_parmesan",
        name = "Eggplant Parmesan",
        calories = 480,
        protein = 18,
        tags = listOf("italian", "vegetarian", "savory", "comfort"),
        emoji = "🍆",
        description = "Breaded and baked eggplant layered with marinara and melted cheese."
    )

    val smoothieBowl = Meal(
        id = "smoothie_bowl",
        name = "Acai Smoothie Bowl",
        calories = 290,
        protein = 6,
        tags = listOf("breakfast", "fruit", "sweet"),
        emoji = "🥥",
        description = "A vibrant, refreshing bowl topped with fresh fruit and seeds."
    )

    val shrimpSkewers = Meal(
        id = "shrimp_skewers",
        name = "Grilled Shrimp Skewers",
        calories = 200,
        protein = 24,
        tags = listOf("seafood", "savory", "lower-calorie", "high-protein"),
        emoji = "🍤",
        description = "Incredibly lean and protein-dense, perfect for cutting phases."
    )
    // 195B Week 10 recommendation revision: more catalog choices for seafood/rice preferences.
    val shrimpRiceBowl = Meal("shrimp_rice_bowl", "Garlic Shrimp Rice Bowl", 470, 32, listOf("seafood", "rice", "savory", "quick"), "🍤", "Garlic shrimp with steamed rice and vegetables.")
    val codRicePlate = Meal("cod_rice_plate", "Lemon Cod and Rice", 410, 34, listOf("fish", "seafood", "rice", "savory", "light"), "🐟", "Lemon-seasoned cod with rice and greens.")
    val chickenRiceBowl = Meal("chicken_rice_bowl", "Ginger Chicken Rice Bowl", 500, 36, listOf("chicken", "rice", "savory", "asian", "high-protein"), "🍚", "Ginger chicken with rice and vegetables.")
    val all = listOf(
        caesarSalad,
        carbonara,
        filetMignon,
        grilledChickenWrap,
        avocadoToast,
        salmonBowl,
        lentilSoup,
        beefStirFry,
        yogurtParfait,
        veggieBurger,
        proteinPancakes,
        tunaSalad,
        margheritaPizza,
        spicyTunaRoll,
        chickenTikkaMasala,
        berryOatmeal,
        steakTacos,
        quinoaSalad,
        porkRamen,
        turkeySandwich,
        eggplantParmesan,
        smoothieBowl,
        shrimpSkewers,
        shrimpRiceBowl,
        codRicePlate,
        chickenRiceBowl
    )
}
