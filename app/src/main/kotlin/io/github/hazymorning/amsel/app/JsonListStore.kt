package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.data.readJson
import io.github.hazymorning.amsel.data.unlessStorageFull
import io.github.hazymorning.amsel.data.writeJson
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer

/** A list that fails to save still counts until Amsel closes. */
internal class JsonListStore<T>(private val file: File, serializer: KSerializer<T>, private val scope: CoroutineScope) {
    private val list = ListSerializer(serializer)
    private val changing = Mutex()
    private val _items = MutableStateFlow<List<T>>(emptyList())

    val items: StateFlow<List<T>> = _items.asStateFlow()

    private val loading = scope.launch(Dispatchers.IO) { _items.value = file.readJson(list).orEmpty() }

    fun change(edit: (List<T>) -> List<T>) {
        scope.launch(Dispatchers.IO) {
            changing.withLock {
                loading.join()
                val next = edit(_items.value)
                unlessStorageFull { file.writeJson(list, next) }
                _items.value = next
            }
        }
    }
}
