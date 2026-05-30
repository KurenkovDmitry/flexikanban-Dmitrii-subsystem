/**
 * @module ProjectsIndex
 * @description Точка входа страницы и связывание presenter/view слоя.
 */

import { useProjectsPresenter } from './hooks/useProjects';
import { useNavigate } from 'react-router-dom';
import { ProjectsView } from './views/projects';

const Projects = () => {
    const props = useProjectsPresenter();
    const navigate = useNavigate();

    /**
     * Открывает страницу выбранного проекта.
     * @param projectId - Идентификатор проекта
     */
    const handleOpenProject = (projectId: string) => {
        navigate(`/projects/${projectId}`);
    };

    return <ProjectsView {...props} openProject={handleOpenProject} />;
};

export default Projects;
