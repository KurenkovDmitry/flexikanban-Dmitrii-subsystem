/**
 * @module ProjectInvitationIndex
 * @description Точка входа страницы приглашения в проект и связывание presenter/view слоя.
 */

import { useProjectInvitationPresenter } from './hooks/useProjectInvitation';
import { ProjectInvitationView } from './views/ProjectInvitation.view';

/**
 * Контейнер страницы приглашения в проект.
 * @returns {JSX.Element} Страница приглашения в проект
 */
const ProjectInvitation = () => {
    const props = useProjectInvitationPresenter();
    return <ProjectInvitationView {...props} />;
};

export default ProjectInvitation;
