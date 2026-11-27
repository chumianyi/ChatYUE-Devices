package io.chatyue.data

/** 智能体：4 个云端预置 + 用户自建。每个智能体必须有一张头像图片。 */
data class ChatAgent(
    val id: String,
    val name: String,
    val desc: String,
    val prompt: String,
    val modelTag: String,
    val source: Int,
    var avatarPath: String? = null,
    var avatarSource: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val SOURCE_CLOUD = 0
        const val SOURCE_LOCAL = 1
    }
    val isCloud: Boolean get() = source == SOURCE_CLOUD
}
