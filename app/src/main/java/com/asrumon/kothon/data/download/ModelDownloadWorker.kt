package com.asrumon.kothon.data.download

import android.content.Context
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.work.*
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class ModelDownloadWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    companion object {
        const val KEY_URL = "key_url"
        const val KEY_FILE_NAME = "key_file_name"
        const val KEY_PROGRESS = "key_progress"
        private const val TAG = "ModelDownloadWorker"

        fun enqueueDownload(context: Context, url: String, fileName: String): LiveData<WorkInfo?> {
            val inputData = workDataOf(
                KEY_URL to url,
                KEY_FILE_NAME to fileName
            )
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(inputData)
                .setConstraints(constraints)
                .addTag(fileName)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "download_$fileName",
                ExistingWorkPolicy.REPLACE,
                request
            )

            return WorkManager.getInstance(context).getWorkInfoByIdLiveData(request.id)
        }
    }

    override suspend fun doWork(): Result {
        val downloadUrl = inputData.getString(KEY_URL) ?: return Result.failure()
        val fileName = inputData.getString(KEY_FILE_NAME) ?: return Result.failure()

        val modelsDir = File(applicationContext.filesDir, "models")
        if (!modelsDir.exists()) {
            modelsDir.mkdirs()
        }

        val targetFile = File(modelsDir, fileName)
        val tempFile = File(modelsDir, "$fileName.tmp")

        try {
            val url = URL(downloadUrl)
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.connect()

            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                Log.e(TAG, "Server returned HTTP ${connection.responseCode}")
                return Result.failure()
            }

            val fileLength = connection.contentLength
            val inputStream = connection.inputStream
            val outputStream = FileOutputStream(tempFile)

            val data = ByteArray(4096)
            var total: Long = 0
            var count: Int

            while (inputStream.read(data).also { count = it } != -1) {
                if (isStopped) {
                    outputStream.close()
                    inputStream.close()
                    tempFile.delete()
                    return Result.failure()
                }

                total += count
                outputStream.write(data, 0, count)

                if (fileLength > 0) {
                    val progress = ((total * 100) / fileLength).toInt()
                    setProgress(workDataOf(KEY_PROGRESS to progress))
                }
            }

            outputStream.flush()
            outputStream.close()
            inputStream.close()

            if (tempFile.exists()) {
                if (targetFile.exists()) targetFile.delete()
                tempFile.renameTo(targetFile)
            }

            return Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Error downloading model", e)
            if (tempFile.exists()) tempFile.delete()
            return Result.failure()
        }
    }
}
