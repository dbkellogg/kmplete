package io.github.dbkellogg.kmplete.storage

class InMemorySecureStorageTest : SecureStorageContract() {
    override fun newStorage(): SecureStorage = InMemorySecureStorage()
}
