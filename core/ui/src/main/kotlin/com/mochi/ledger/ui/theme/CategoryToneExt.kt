package com.mochi.ledger.ui.theme

import com.mochi.ledger.data.CategoryEntity

fun categoryTone(category: CategoryEntity?, tones: MochiTones): CategoryTone =
    categoryTone(category?.id, category?.parentId, category?.iconKey, tones)
