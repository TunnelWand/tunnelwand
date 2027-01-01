package com.tunnelwand.core.domain.usecase

import com.tunnelwand.core.common.Result
import com.tunnelwand.core.domain.port.FileRepository
import com.tunnelwand.core.domain.rule.SharedPath
import javax.inject.Inject

/** Turns a desktop path into what may be shown or shared. */
class DisplayPathUseCase @Inject constructor(
    private val fileRepository: FileRepository,
) {
    suspend operator fun invoke(path: String): String = SharedPath.display(path, roots())

    suspend fun crumbs(path: String): List<SharedPath.Crumb> = SharedPath.crumbs(path, roots())

    /** Empty when the desktop cannot be asked; callers then show the name alone. */
    private suspend fun roots(): List<SharedPath.Root> =
        (fileRepository.browseFolder("") as? Result.Success)?.data
            .orEmpty()
            .map { SharedPath.Root(it.name, it.path) }
}
