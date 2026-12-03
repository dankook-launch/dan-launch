import { useState } from 'react';
import { Link } from 'react-router';
import { label } from '@/shared/lib/format';
import { Money, ProgressBar, Remaining } from '@/shared/ui';
import type { ProjectCard } from '../api';

export function ProjectCardView({ project }: { project: ProjectCard }) {
  const [broken, setBroken] = useState(false);
  return (
    <Link
      to={`/projects/${project.projectId}`}
      data-testid={`project-card-${project.projectId}`}
      className="group flex flex-col overflow-hidden rounded-2xl border border-line bg-white shadow-sm transition hover:-translate-y-0.5 hover:shadow-md"
    >
      <div className="aspect-video bg-gray-100">
        {!broken && (
          <img
            src={project.imageUrl}
            alt=""
            loading="lazy"
            onError={() => setBroken(true)}
            className="h-full w-full object-cover"
          />
        )}
      </div>
      <div className="flex flex-1 flex-col gap-2 p-4">
        <p className="text-xs font-semibold text-brand-700">
          {label('category', project.category)}
        </p>
        <h3 className="line-clamp-2 font-bold group-hover:text-brand-700">
          {project.name}
        </h3>
        <p className="text-sm text-muted">
          {project.teamName} · {project.progressStage}
        </p>
        <div className="mt-auto space-y-1 pt-2">
          <ProgressBar percent={project.percent} />
          <div className="flex justify-between text-sm">
            <span>
              모인 금액 <Money value={project.raisedAmount} />
            </span>
            <span className="text-muted">
              <Remaining end={project.endAt} />
            </span>
          </div>
        </div>
      </div>
    </Link>
  );
}
